package net.ofatech.controlcore.application.slowdown;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.domain.model.server.SlowdownState;
import net.ofatech.controlcore.domain.ports.config.SlowdownStore;
import net.ofatech.controlcore.domain.ports.game.LoadControl;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.ports.system.ServerHealth;

/**
 * Lowers the view distance, and spawning, while the server lags. Everything is written down before it is changed, and a
 * value somebody else sets meanwhile is theirs until the server has been healthy again.
 */
public final class SlowdownService {

    private static final int STEP = 2;
    private static final Duration BEFORE_STEP_DOWN = Duration.ofSeconds(60);
    private static final Duration BEFORE_STEP_UP = Duration.ofMinutes(5);
    private static final Duration RELAPSE = Duration.ofMinutes(5);
    private static final Duration HOLD = Duration.ofMinutes(30);

    private final LoadControl load;
    private final SlowdownStore store;
    private final ServerHealth health;
    private final Clock clock;
    private final SlowdownSettings settings;
    private final ServerConfigEditor serverConfig;
    private final Scheduler scheduler;
    private final Log log;

    private SlowdownState state;
    private Instant lowSince;
    private Instant healthySince;
    private Instant steppedUp;
    private Instant holdUntil;
    private boolean stopped;
    private boolean viewIsTheirs;
    private List<String> leftByACrash = List.of();
    private final Set<String> spawningIsTheirs = new HashSet<>();

    public SlowdownService(
            LoadControl load,
            SlowdownStore store,
            ServerHealth health,
            Clock clock,
            SlowdownSettings settings,
            ServerConfigEditor serverConfig,
            Scheduler scheduler,
            Log log) {
        this.load = load;
        this.store = store;
        this.health = health;
        this.clock = clock;
        this.settings = settings;
        this.serverConfig = serverConfig;
        this.scheduler = scheduler;
        this.log = log;
    }

    /**
     * Restores what a crash left; worlds load after plugins start, so those are tried again on every tick. Only here
     * may any value down to the lowest one set be ours: a save of the config or a stop half way can leave it behind.
     */
    synchronized void recover() {
        SlowdownState left = state();
        if (left.viewOld() > 0) {
            int view = load.viewDistance();
            if (view >= left.viewLowest() && view <= left.viewOld()) {
                putViewBack();
            } else {
                viewIsTheirs = true;
                remember(left.withoutView());
            }
        }
        forgetSpawningOthersTurnedOn();
        remember(state().withSpawningOff(restoreSpawning()));
        leftByACrash = state().spawningOff();
    }

    synchronized void tick() {
        if (stopped) {
            return;
        }
        restoreLateWorlds();
        if (!settings.on()) {
            lowSince = null;
            healthySince = null;
            restore();
            return;
        }
        forgetWhatOthersChanged();
        if (!settings.spawning() && !state().spawningOff().isEmpty()) {
            remember(state().withSpawningOff(restoreSpawning()));
        }
        Instant now = clock.now();
        double speed = slowestWorld();
        if (speed < settings.below()) {
            healthySince = null;
            if (lowSince == null) {
                lowSince = now;
            } else if (!now.isBefore(lowSince.plus(BEFORE_STEP_DOWN))) {
                if (steppedUp != null && lowSince.isBefore(steppedUp.plus(RELAPSE))) {
                    holdUntil = now.plus(HOLD);
                    steppedUp = null;
                }
                stepDown();
                lowSince = now;
            }
        } else if (speed > settings.above()) {
            lowSince = null;
            if (healthySince == null) {
                healthySince = now;
            } else if (!now.isBefore(healthySince.plus(BEFORE_STEP_UP))) {
                viewIsTheirs = false;
                spawningIsTheirs.clear();
                if ((holdUntil == null || !now.isBefore(holdUntil)) && stepUp()) {
                    steppedUp = now;
                    healthySince = now;
                }
            }
        } else {
            lowSince = null;
            healthySince = null;
        }
    }

    /** The server is stopping: put everything back, and lower nothing after that. */
    synchronized void stop() {
        stopped = true;
        restore();
    }

    /** Puts back everything that is still ours to put back. */
    synchronized void restore() {
        forgetWhatOthersChanged();
        putViewBack();
        remember(state().withSpawningOff(restoreSpawning()));
    }

    /** An admin wrote this server or world value, perhaps the very one we had set. Called on the admin's thread. */
    synchronized void changedByAdmin(Optional<String> world, String path) {
        SlowdownState next;
        if (world.isEmpty() && path.equals("MaxViewRadius")) {
            viewIsTheirs = true;
            next = state().withoutView();
        } else if (world.isPresent() && path.equals("IsSpawningNPC")) {
            spawningIsTheirs.add(world.get());
            leftByACrash = leftByACrash.stream()
                    .filter(left -> !left.equals(world.get()))
                    .toList();
            next = state().withSpawningOff(without(world.get()));
        } else {
            return;
        }
        if (!next.equals(state)) {
            state = next;
            scheduler.runApart(this::save);
        }
    }

    private synchronized void save() {
        store.save(state);
    }

    private SlowdownState state() {
        if (state == null) {
            state = store.load();
        }
        return state;
    }

    private void remember(SlowdownState next) {
        if (!next.equals(state())) {
            state = next;
            store.save(next);
        }
    }

    private void forgetWhatOthersChanged() {
        SlowdownState now = state();
        if (now.viewOld() > 0 && load.viewDistance() != now.viewSet()) {
            viewIsTheirs = true;
            remember(now.withoutView());
        }
        forgetSpawningOthersTurnedOn();
    }

    private void forgetSpawningOthersTurnedOn() {
        for (String world : state().spawningOff()) {
            if (load.spawning(world).orElse(false)) {
                spawningIsTheirs.add(world);
                remember(state().withSpawningOff(without(world)));
            }
        }
    }

    private void stepDown() {
        SlowdownState now = state();
        if (!store.usable()) {
            return;
        }
        int view = load.viewDistance();
        int lower = Math.max(settings.viewMinimum(), view - STEP);
        boolean lowerView = !viewIsTheirs && lower < view;
        List<String> stop = settings.spawning()
                ? health.worlds().stream()
                        .map(ServerHealth.WorldHealth::name)
                        .filter(world -> !spawningIsTheirs.contains(world))
                        .filter(world -> load.spawning(world).orElse(false))
                        .toList()
                : List.of();
        if (!lowerView && stop.isEmpty()) {
            return;
        }
        List<String> off = new ArrayList<>(now.spawningOff());
        off.addAll(stop);
        SlowdownState next = now.withSpawningOff(off);
        if (lowerView) {
            boolean first = now.viewOld() == 0;
            next = new SlowdownState(
                    first ? view : now.viewOld(), lower, first ? lower : Math.min(lower, now.viewLowest()), off);
        }
        if (!store.save(next)) {
            return;
        }
        state = next;
        if (lowerView) {
            setView(lower, false);
        }
        stop.forEach(world -> setSpawning(world, false));
    }

    /** Spawning comes back with the last step of the view distance. */
    private boolean stepUp() {
        SlowdownState now = state();
        if (now.viewOld() == 0 && now.spawningOff().isEmpty()) {
            return false;
        }
        int higher = Math.min(now.viewOld(), load.viewDistance() + STEP);
        if (higher < now.viewOld()) {
            remember(new SlowdownState(now.viewOld(), higher, now.viewLowest(), now.spawningOff()));
            setView(higher, false);
        } else {
            restore();
        }
        return true;
    }

    /** The old value is saved, because a save by somebody else may have left a lowered one in the file. */
    private void putViewBack() {
        if (state().viewOld() == 0) {
            return;
        }
        try {
            setView(state().viewOld(), true);
            remember(state().withoutView());
        } catch (RuntimeException e) {
            log.error("Could not put the view distance back to " + state().viewOld(), e);
        }
    }

    private void restoreLateWorlds() {
        if (leftByACrash.isEmpty()) {
            return;
        }
        List<String> loaded = leftByACrash.stream()
                .filter(world -> load.spawning(world).isPresent())
                .toList();
        loaded.forEach(world -> {
            setSpawning(world, true);
            remember(state().withSpawningOff(without(world)));
        });
        leftByACrash =
                leftByACrash.stream().filter(world -> !loaded.contains(world)).toList();
    }

    /** @return the worlds that are still to be restored: not loaded yet, or the change failed */
    private List<String> restoreSpawning() {
        List<String> later = new ArrayList<>();
        for (String world : state().spawningOff()) {
            try {
                if (load.spawning(world).isPresent()) {
                    setSpawning(world, true);
                } else if (load.exists(world)) {
                    later.add(world);
                }
            } catch (RuntimeException e) {
                log.error("Could not turn spawning back on in world " + world, e);
                later.add(world);
            }
        }
        return later;
    }

    private void setView(int chunks, boolean save) {
        serverConfig.quietly(Optional.empty(), "MaxViewRadius", () -> load.setViewDistance(chunks, save));
    }

    private void setSpawning(String world, boolean on) {
        serverConfig.quietly(Optional.of(world), "IsSpawningNPC", () -> load.setSpawning(world, on));
    }

    private List<String> without(String world) {
        return state().spawningOff().stream().filter(off -> !off.equals(world)).toList();
    }

    /** The share of its own target the slowest world with players reaches; 1 when there is none. */
    private double slowestWorld() {
        return health.worlds().stream()
                .filter(world -> world.ticking() && !world.paused() && world.players() > 0)
                .filter(world -> world.targetTps() > 0 && world.tickMillis() > 0)
                .mapToDouble(world -> Math.min(1, 1000.0 / world.tickMillis() / world.targetTps()))
                .min()
                .orElse(1);
    }
}
