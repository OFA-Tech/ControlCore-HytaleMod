package net.ofatech.controlcore.application.slowdown;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.application.automation.NotificationService;
import net.ofatech.controlcore.application.files.LatestWrite;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.history.HeldChanges;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.SlowdownChanged;
import net.ofatech.controlcore.domain.guard.RepeatedFailure;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.server.SlowdownState;
import net.ofatech.controlcore.domain.model.server.SlowdownStatus;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.SlowdownStore;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.LoadControl;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.ports.system.ServerHealth;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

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
    private static final Duration SHORTEST_PAUSE = Duration.ofMinutes(1);
    private static final Duration LONGEST_PAUSE = Duration.ofHours(24);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    public static final String RESTORE = "slowdown:restore";
    public static final String PAUSE = "slowdown:pause";

    private final LoadControl load;
    private final SlowdownStore store;
    private final LatestWrite<SlowdownState> file;
    private final RepeatedFailure viewFailures = new RepeatedFailure(System::nanoTime);
    private final ServerHealth health;
    private final Clock clock;
    private final SlowdownSettings settings;
    private final ServerConfigEditor serverConfig;
    private final Scheduler scheduler;
    private final Log log;
    private final ChangeHistory history;
    private final NotificationService notifications;
    private final Texts texts;
    private final EventPublisher publisher;
    private final SettingPermissionPolicy policy;

    private SlowdownState state;
    /** Goes up with everything that makes a planned step stale. */
    private volatile int generation;
    /** One at a time, or a disk that hangs would collect a thread for every step. */
    private volatile boolean writingStep;
    /** A step waiting for its record to be written; only the timer's thread touches it. */
    private Lowering planned;

    private Instant pausedUntil;
    private boolean changed;
    private Instant lowSince;
    private Instant healthySince;
    private Instant steppedUp;
    private Instant holdUntil;
    private boolean stopped;
    private boolean viewIsTheirs;
    private List<String> leftByACrash = List.of();
    private final Set<String> spawningIsTheirs = new HashSet<>();
    private final Set<String> failing = new HashSet<>();

    public SlowdownService(
            LoadControl load,
            SlowdownStore store,
            ServerHealth health,
            Clock clock,
            SlowdownSettings settings,
            ServerConfigEditor serverConfig,
            Scheduler scheduler,
            Log log,
            ChangeHistory history,
            NotificationService notifications,
            Texts texts,
            EventPublisher publisher,
            SettingPermissionPolicy policy) {
        this.history = history;
        this.notifications = notifications;
        this.texts = texts;
        this.publisher = publisher;
        this.policy = policy;
        this.load = load;
        this.store = store;
        this.health = health;
        this.clock = clock;
        this.settings = settings;
        this.serverConfig = serverConfig;
        this.scheduler = scheduler;
        this.log = log;
        this.file = new LatestWrite<>("What slowdown protection lowered", store::save, scheduler, clock, log);
    }

    /**
     * Restores what a crash left; worlds load after plugins start, so those are tried again on every tick. Only here
     * may any value down to the lowest one set be ours: a save of the config or a stop half way can leave it behind.
     */
    void recover() {
        change(this::recoverLocked);
    }

    private void recoverLocked() {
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

    void tick() {
        try {
            file.retry();
        } finally {
            step();
        }
    }

    private void step() {
        change(this::tickLocked);
        Lowering step = planned;
        planned = null;
        if (step == null || writingStep) {
            return;
        }
        writingStep = true;
        boolean started = false;
        try {
            scheduler.runApart(() -> writeThenLower(step));
            started = true;
        } finally {
            // Never written otherwise: the thread may already have cleared it.
            if (!started) {
                writingStep = false;
            }
        }
    }

    /**
     * Written before anything is lowered, and waited for apart, so that no page and no timer waits for the disk. A step
     * that something overtook meanwhile is not written at all.
     */
    private void writeThenLower(Lowering step) {
        try {
            if (file.now(step.next(), () -> step.generation() == generation)) {
                scheduler.inTurn(() -> {
                    change(() -> lower(step));
                    return null;
                });
            }
        } finally {
            writingStep = false;
        }
    }

    private void tickLocked() {
        if (stopped) {
            return;
        }
        restoreLateWorlds();
        if (!settings.on()) {
            pausedUntil = null;
        }
        if (!settings.on() || paused()) {
            lowSince = null;
            healthySince = null;
            restoreLocked();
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
    void stop() {
        try {
            change(() -> {
                stopped = true;
                restoreLocked();
            });
        } finally {
            file.stop(LatestWrite.AT_STOP);
        }
    }

    /** Puts back everything that is still ours to put back. */
    private void restoreLocked() {
        generation++;
        forgetWhatOthersChanged();
        putViewBack();
        remember(state().withSpawningOff(restoreSpawning()));
    }

    public boolean mayManage(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    public Result<SlowdownStatus> status(Optional<PlayerId> who) {
        return mayManage(who) ? Result.success(now()) : forbidden();
    }

    public Result<Void> restoreNow(Optional<PlayerId> who) {
        if (!mayManage(who)) {
            return forbidden();
        }
        change(() -> {
            lowSince = null;
            restoreLocked();
        });
        return Result.success();
    }

    public Result<Void> pause(Optional<PlayerId> who, Duration time) {
        if (!mayManage(who)) {
            return forbidden();
        }
        if (time.compareTo(SHORTEST_PAUSE) < 0 || time.compareTo(LONGEST_PAUSE) > 0) {
            return Result.failure(Error.validation(
                    "Slowdown.Pause",
                    Text.key("controlcore.errors.slowdown.pause", "A pause is from 1 minute to 24 hours.")));
        }
        if (!settings.on()) {
            return Result.failure(Error.conflict(
                    "Slowdown.Off", Text.key("controlcore.errors.slowdown.off", "Slowdown protection is off.")));
        }
        change(() -> {
            restoreLocked();
            pausedUntil = clock.now().plus(time);
            history.record(Kind.SLOWDOWN, "pause", "", String.valueOf(time.toMinutes()), false);
            changed = true;
        });
        return Result.success();
    }

    /** What is lowered, for the command and the Health page, where the lines carry their buttons. */
    public synchronized DiagnosticsView.Section section(Translator tr) {
        SlowdownStatus now = now();
        boolean lowered =
                now.normalViewDistance() > 0 || !now.worldsWithoutSpawning().isEmpty();
        String state = !now.on()
                ? tr.t("controlcore.slowdown.state.off")
                : now.pausedUntil()
                        .map(until -> tr.t(
                                "controlcore.slowdown.state.paused",
                                "time",
                                TIME.format(until.atZone(ZoneId.systemDefault()))))
                        .orElseGet(() -> tr.t(
                                lowered
                                        ? "controlcore.slowdown.state.lowered"
                                        : "controlcore.slowdown.state.watching"));
        List<DiagnosticsView.Line> lines = new ArrayList<>();
        if (file.unsaved()) {
            lines.add(new DiagnosticsView.Line(
                    tr.t("controlcore.slowdown.label.state"), tr.t("controlcore.saves.not_saved_yet"), true));
        }
        boolean pausable = now.on() && now.pausedUntil().isEmpty();
        lines.add(new DiagnosticsView.Line(
                tr.t("controlcore.slowdown.label.state"),
                state,
                lowered,
                "",
                pausable ? PAUSE : "",
                pausable ? tr.t("controlcore.slowdown.button.pause") : ""));
        if (now.on()) {
            lines.add(new DiagnosticsView.Line(
                    tr.t("controlcore.slowdown.label.speed"),
                    tr.t("controlcore.slowdown.value.speed", "percent", now.speedPercent()),
                    false));
        }
        lines.add(new DiagnosticsView.Line(
                tr.t("controlcore.slowdown.label.view"),
                now.normalViewDistance() > 0
                        ? tr.t(
                                "controlcore.slowdown.value.view",
                                "view",
                                now.viewDistance(),
                                "normal",
                                now.normalViewDistance())
                        : String.valueOf(now.viewDistance()),
                now.normalViewDistance() > 0,
                "",
                lowered ? RESTORE : "",
                lowered ? tr.t("controlcore.slowdown.button.restore") : ""));
        if (!now.worldsWithoutSpawning().isEmpty()) {
            lines.add(new DiagnosticsView.Line(
                    tr.t("controlcore.slowdown.label.spawning"), String.join(", ", now.worldsWithoutSpawning()), true));
        }
        return new DiagnosticsView.Section(tr.t("controlcore.slowdown.title"), lines);
    }

    /** For the server config row of the view distance. */
    synchronized Optional<Text> viewNote() {
        int normal = state().viewOld();
        return normal == 0
                ? Optional.empty()
                : Optional.of(
                        Text.key("controlcore.slowdown.config_note", "Lowered by slowdown protection, normally {view}.")
                                .with("view", normal));
    }

    private synchronized SlowdownStatus now() {
        return new SlowdownStatus(
                settings.on(),
                (int) Math.round(slowestWorld() * 100),
                load.viewDistance(),
                state().viewOld(),
                state().spawningOff(),
                paused() ? Optional.of(pausedUntil) : Optional.empty());
    }

    private boolean paused() {
        return pausedUntil != null && clock.now().isBefore(pausedUntil);
    }

    /** History inside the lock keeps its order; other mods and admins hear of it after. */
    private void change(Runnable work) {
        HeldChanges.during(() -> {
            synchronized (this) {
                work.run();
                if (changed) {
                    changed = false;
                    SlowdownStatus status = now();
                    HeldChanges.send(() -> publisher.publish(new SlowdownChanged(status)));
                }
            }
            return null;
        });
    }

    private static <T> Result<T> forbidden() {
        return Result.failure(Error.forbidden(
                "Slowdown.Forbidden",
                Text.key("controlcore.errors.slowdown.forbidden", "Only admins can see slowdown protection.")));
    }

    private void tell(String key, Object... nameValuePairs) {
        HeldChanges.send(() -> notifications.toEachAdmin(
                player -> texts.forPlayer(Optional.of(player)).t(key, nameValuePairs)));
    }

    /** An admin wrote this server or world value, perhaps the very one we had set. Called on the admin's thread. */
    synchronized void changedByAdmin(Optional<String> world, String path) {
        SlowdownState next;
        generation++;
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
        remember(next);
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
            generation++;
            file.later(next);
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
        planned = new Lowering(next, view, lowerView, stop, generation);
    }

    private void lower(Lowering step) {
        if (step.generation() != generation || load.viewDistance() != step.view()) {
            // Something happened while it was written, so what is on disk must say what is true now.
            file.later(state);
            return;
        }
        state = step.next();
        if (step.lowerView()) {
            setView(state.viewSet(), false);
        }
        step.stop().forEach(world -> setSpawning(world, false));
    }

    private record Lowering(SlowdownState next, int view, boolean lowerView, List<String> stop, int generation) {}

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
            restoreLocked();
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
            viewFailures.succeeded();
        } catch (RuntimeException e) {
            viewFailures.log(log, "Could not put the view distance back to " + state().viewOld(), e);
        }
    }

    private void restoreLateWorlds() {
        if (leftByACrash.isEmpty()) {
            return;
        }
        List<String> restored = leftByACrash.stream()
                .filter(world -> load.spawning(world).isPresent() ? turnSpawningOn(world) : !load.exists(world))
                .toList();
        restored.forEach(world -> remember(state().withSpawningOff(without(world))));
        leftByACrash =
                leftByACrash.stream().filter(world -> !restored.contains(world)).toList();
    }

    /** A world that fails is tried again on every tick, so it is logged only the first time. */
    private boolean turnSpawningOn(String world) {
        try {
            setSpawning(world, true);
            failing.remove(world);
            return true;
        } catch (RuntimeException e) {
            if (failing.add(world)) {
                log.error("Could not turn spawning back on in world " + world, e);
            }
            return false;
        }
    }

    /** @return the worlds that are still to be restored: not loaded yet, or the change failed */
    private List<String> restoreSpawning() {
        List<String> later = new ArrayList<>();
        for (String world : state().spawningOff()) {
            boolean loaded = load.spawning(world).isPresent();
            if (loaded ? !turnSpawningOn(world) : load.exists(world)) {
                later.add(world);
            }
        }
        return later;
    }

    private void setView(int chunks, boolean save) {
        int before = load.viewDistance();
        serverConfig.quietly(Optional.empty(), "MaxViewRadius", () -> load.setViewDistance(chunks, save));
        if (before != chunks) {
            history.record(Kind.SLOWDOWN, "view-distance", String.valueOf(before), String.valueOf(chunks), false);
            tell("controlcore.slowdown.view_changed", "from", before, "to", chunks);
            changed = true;
        }
    }

    private void setSpawning(String world, boolean on) {
        boolean before = load.spawning(world).orElse(on);
        serverConfig.quietly(Optional.of(world), "IsSpawningNPC", () -> load.setSpawning(world, on));
        if (before != on) {
            history.record(Kind.SLOWDOWN, "spawning:" + world, before ? "on" : "off", on ? "on" : "off", false);
            tell(on ? "controlcore.slowdown.spawning_on" : "controlcore.slowdown.spawning_off", "world", world);
            changed = true;
        }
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
