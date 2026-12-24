package net.ofatech.controlcore.application.slowdown;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.server.SlowdownState;
import net.ofatech.controlcore.domain.ports.config.SlowdownStore;
import net.ofatech.controlcore.domain.ports.game.LoadControl;
import net.ofatech.controlcore.domain.ports.system.Clock;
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

    private SlowdownState state;
    private Instant lowSince;
    private Instant healthySince;
    private Instant steppedUp;
    private Instant holdUntil;
    private boolean viewIsTheirs;
    private List<String> leftByACrash = List.of();
    private final Set<String> spawningIsTheirs = new HashSet<>();

    public SlowdownService(
            LoadControl load, SlowdownStore store, ServerHealth health, Clock clock, SlowdownSettings settings) {
        this.load = load;
        this.store = store;
        this.health = health;
        this.clock = clock;
        this.settings = settings;
    }

    /** Restores what a crash left; worlds load after plugins start, so those are tried again on every tick. */
    synchronized void recover() {
        restore();
        leftByACrash = state().spawningOff();
    }

    synchronized void tick() {
        if (!leftByACrash.isEmpty()) {
            List<String> loaded = leftByACrash.stream()
                    .filter(world -> load.spawning(world).isPresent())
                    .toList();
            loaded.forEach(world -> {
                load.setSpawning(world, true);
                remember(new SlowdownState(state().viewOld(), state.viewSet(), state.viewBefore(), without(world)));
            });
            leftByACrash = leftByACrash.stream()
                    .filter(world -> !loaded.contains(world))
                    .toList();
        }
        if (!settings.on()) {
            lowSince = null;
            healthySince = null;
            restore();
            return;
        }
        forgetWhatOthersChanged();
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

    /** Puts back everything that is still ours to put back. */
    synchronized void restore() {
        forgetWhatOthersChanged();
        if (state().viewOld() > 0) {
            load.setViewDistance(state.viewOld());
        }
        remember(new SlowdownState(0, 0, 0, restoreSpawning()));
    }

    /** An admin wrote this server or world value, perhaps the very one we had set. */
    synchronized void changedByAdmin(Optional<String> world, String path) {
        if (world.isEmpty() && path.equals("MaxViewRadius")) {
            viewIsTheirs = true;
            remember(new SlowdownState(0, 0, 0, state().spawningOff()));
        } else if (world.isPresent() && path.equals("IsSpawningNPC")) {
            spawningIsTheirs.add(world.get());
            remember(new SlowdownState(state().viewOld(), state.viewSet(), state.viewBefore(), without(world.get())));
        }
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
        int view = load.viewDistance();
        if (now.viewOld() > 0 && view != now.viewSet() && view != now.viewBefore()) {
            viewIsTheirs = true;
            remember(new SlowdownState(0, 0, 0, now.spawningOff()));
        }
        for (String world : state.spawningOff()) {
            if (load.spawning(world).orElse(false)) {
                spawningIsTheirs.add(world);
                remember(new SlowdownState(state.viewOld(), state.viewSet(), state.viewBefore(), without(world)));
            }
        }
    }

    private void stepDown() {
        if (!store.usable()) {
            return;
        }
        SlowdownState now = state();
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
        SlowdownState next = lowerView
                ? new SlowdownState(now.viewOld() > 0 ? now.viewOld() : view, lower, view, off)
                : new SlowdownState(now.viewOld(), now.viewSet(), now.viewBefore(), off);
        if (!store.save(next)) {
            return;
        }
        state = next;
        if (lowerView) {
            load.setViewDistance(lower);
        }
        stop.forEach(world -> load.setSpawning(world, false));
    }

    /** Spawning comes back with the last step of the view distance. */
    private boolean stepUp() {
        SlowdownState now = state();
        if (now.viewOld() == 0 && now.spawningOff().isEmpty()) {
            return false;
        }
        int view = load.viewDistance();
        int higher = Math.min(now.viewOld(), view + STEP);
        if (higher < now.viewOld()) {
            remember(new SlowdownState(now.viewOld(), higher, view, now.spawningOff()));
            load.setViewDistance(higher);
        } else {
            restore();
        }
        return true;
    }

    /** @return the worlds that are not loaded, so they are still to be restored */
    private List<String> restoreSpawning() {
        List<String> later = new ArrayList<>();
        for (String world : state().spawningOff()) {
            if (load.spawning(world).isPresent()) {
                load.setSpawning(world, true);
            } else {
                later.add(world);
            }
        }
        return later;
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
