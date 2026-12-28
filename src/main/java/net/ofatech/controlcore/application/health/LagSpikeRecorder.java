package net.ofatech.controlcore.application.health;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.application.component.ModTask;
import net.ofatech.controlcore.application.component.TaskSchedule;
import net.ofatech.controlcore.domain.model.health.LagSpike;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.LagSpikeStore;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.ports.system.ServerHealth;
import net.ofatech.controlcore.domain.ports.system.ServerHealth.WorldHealth;

/** Records lag spikes from one sample per world every {@link LagSpikeTask#PERIOD}. */
@AutoService(ModTask.class)
public final class LagSpikeRecorder implements ModTask {

    static final int MAX_SPIKES = 200;
    static final Duration MAX_AGE = Duration.ofDays(30);
    static final int TPS_SAMPLES = (int) (Duration.ofHours(1).toSeconds() / LagSpikeTask.PERIOD.toSeconds());

    private final ServerHealth health;
    private final LagSpikeStore store;
    private final LagSpikeSettings settings;
    private final SpikeActivity activity;
    private final Clock clock;
    private final Log log;

    private final Map<String, LagSpike> open = new HashMap<>();
    private final Map<String, Instant> lastSeen = new HashMap<>();
    private final Map<String, Deque<Double>> tpsSamples = new HashMap<>();
    private volatile Map<String, List<Double>> recentTps = Map.of();
    private List<LagSpike> history = new ArrayList<>();
    /** Published by each run, so that the Health tab never waits for a file write. */
    private volatile List<LagSpike> snapshot;

    private boolean loaded;
    private boolean toldNewer;
    private boolean dirty;
    private boolean toldWorldsFailed;

    public LagSpikeRecorder(
            ServerHealth health,
            LagSpikeStore store,
            LagSpikeSettings settings,
            SpikeActivity activity,
            Clock clock,
            Log log) {
        this.health = health;
        this.store = store;
        this.settings = settings;
        this.activity = activity;
        this.clock = clock;
        this.log = log;
    }

    @Override
    public TaskSchedule schedule() {
        return TaskSchedule.every(LagSpikeTask.PERIOD);
    }

    @Override
    public boolean runOnShutdown() {
        return true;
    }

    @Override
    public synchronized void run() {
        load();
        if (!settings.historyOn()) {
            tpsSamples.clear();
            recentTps = Map.of();
            for (String world : List.copyOf(open.keySet())) {
                close(world, lastSeen.getOrDefault(world, clock.now()));
            }
            snapshot = List.copyOf(closedHistory());
            persistIfNeeded();
            return;
        }
        Instant now = clock.now();
        String during = spikeDuring();
        Map<String, Boolean> present = new HashMap<>();
        List<WorldHealth> worlds;
        try {
            worlds = health.worlds();
            toldWorldsFailed = false;
        } catch (RuntimeException e) {
            if (!toldWorldsFailed) {
                toldWorldsFailed = true;
                log.error("Could not read the worlds for lag-spike history", e);
            }
            prune(now);
            snapshot = List.copyOf(closedHistory());
            persistIfNeeded();
            return;
        }
        for (WorldHealth world : worlds) {
            if (world == null || world.name() == null) {
                continue;
            }
            present.put(world.name(), true);
            lastSeen.put(world.name(), now);
            sample(world, now, during);
            keepTps(world);
        }
        tpsSamples.keySet().retainAll(present.keySet());
        Map<String, List<Double>> published = new HashMap<>();
        tpsSamples.forEach((world, samples) -> published.put(world, List.copyOf(samples)));
        recentTps = Map.copyOf(published);
        List<String> gone = new ArrayList<>();
        for (String world : open.keySet()) {
            if (!present.containsKey(world)) {
                gone.add(world);
            }
        }
        for (String world : gone) {
            close(world, lastSeen.getOrDefault(world, now));
        }
        lastSeen.keySet().removeIf(world -> !present.containsKey(world));
        prune(now);
        snapshot = List.copyOf(closedHistory());
        persistIfNeeded();
    }

    @Override
    public synchronized void runOnStop() {
        load();
        if (!open.isEmpty()) {
            markDirty();
        }
        persistIfNeeded();
    }

    public List<LagSpike> spikes() {
        if (!settings.historyOn()) {
            return List.of();
        }
        List<LagSpike> current = snapshot;
        return current != null ? current : firstSnapshot();
    }

    private synchronized List<LagSpike> firstSnapshot() {
        if (snapshot == null) {
            load();
            snapshot = List.copyOf(closedHistory());
        }
        return snapshot;
    }

    /** The last hour of TPS samples of each world, oldest first. Kept in memory only. */
    public Map<String, List<Double>> recentTps() {
        return settings.historyOn() ? recentTps : Map.of();
    }

    private void keepTps(WorldHealth world) {
        double tps = LagSpikeRule.tps(world.tickMillis());
        if (tps < 0 || !world.ticking() || world.paused()) {
            return;
        }
        Deque<Double> samples = tpsSamples.computeIfAbsent(world.name(), name -> new ArrayDeque<>());
        samples.addLast(Math.min(tps, world.targetTps()));
        if (samples.size() > TPS_SAMPLES) {
            samples.removeFirst();
        }
    }

    private void sample(WorldHealth world, Instant at, String during) {
        LagSpike existing = open.get(world.name());
        if (!LagSpikeRule.lagging(world, settings.lagSpikeTps(), settings.lagSpikeTickMillis())) {
            if (existing != null) {
                close(world.name(), at);
            }
            return;
        }
        int players = world.players();
        int entities = world.entities();
        double tps = LagSpikeRule.tps(world.tickMillis());
        double worstTick = world.worstTickMillis();
        if (existing == null) {
            open.put(world.name(), new LagSpike(world.name(), at, null, 0, tps, worstTick, players, entities, during));
            markDirty();
            return;
        }
        int length = Math.max(0, (int) Duration.between(existing.start(), at).getSeconds());
        LagSpike sample =
                new LagSpike(world.name(), existing.start(), at, length, tps, worstTick, players, entities, during);
        boolean worse = LagSpikeRule.worse(sample, existing);
        double lowestTps = knownMin(existing.lowestTps(), tps);
        double worst = knownMax(existing.worstTickMillis(), worstTick);
        open.put(
                world.name(),
                new LagSpike(
                        world.name(),
                        existing.start(),
                        null,
                        length,
                        lowestTps,
                        worst,
                        worse ? players : existing.players(),
                        worse ? entities : existing.entities(),
                        worse ? during : existing.during()));
        // Not saved while open: it is written when it opens, when it ends and when the server stops.
    }

    private static double knownMin(double first, double second) {
        if (first < 0) {
            return second;
        }
        return second < 0 ? first : Math.min(first, second);
    }

    private static double knownMax(double first, double second) {
        if (first < 0) {
            return second;
        }
        return second < 0 ? first : Math.max(first, second);
    }

    private void markDirty() {
        dirty = true;
    }

    private void close(String world, Instant at) {
        LagSpike spike = open.remove(world);
        if (spike == null) {
            return;
        }
        int length = Math.max(0, (int) Duration.between(spike.start(), at).getSeconds());
        record(new LagSpike(
                world,
                spike.start(),
                at.isBefore(spike.start()) ? spike.start() : at,
                length,
                spike.lowestTps(),
                spike.worstTickMillis(),
                spike.players(),
                spike.entities(),
                spike.during()));
    }

    private void record(LagSpike closed) {
        mergeInto(history, closed);
        history.sort(Comparator.comparing(LagSpike::start).reversed());
        prune(clock.now());
        markDirty();
    }

    private static void mergeInto(List<LagSpike> list, LagSpike spike) {
        for (int i = 0; i < list.size(); i++) {
            LagSpike saved = list.get(i);
            if (saved.world().equals(spike.world()) && LagSpikeRule.withinGap(saved.end(), spike.start())) {
                list.set(i, LagSpikeRule.merge(saved, spike));
                return;
            }
        }
        list.add(spike);
    }

    private void prune(Instant now) {
        int before = history.size();
        history.removeIf(spike ->
                spike.end() != null && Duration.between(spike.end(), now).compareTo(MAX_AGE) > 0);
        while (history.size() > MAX_SPIKES) {
            history.remove(history.size() - 1);
        }
        if (history.size() != before) {
            markDirty();
        }
    }

    private void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        // Read the file first: store.newer() is only set while reading, so checking it before load()
        // would never see a newer file and the warning would never be logged.
        store.load().ifPresent(loaded -> {
            this.history = new ArrayList<>(loaded);
            this.history.sort(Comparator.comparing(LagSpike::start).reversed());
        });
        if (store.newer() && !toldNewer) {
            toldNewer = true;
            log.warn("LagSpikes.json was made by a newer version of ControlCore; it is left untouched");
        }
    }

    private void persistIfNeeded() {
        if (!dirty) {
            return;
        }
        dirty = !store.save(closedHistory());
    }

    private List<LagSpike> closedHistory() {
        List<LagSpike> result = new ArrayList<>(history);
        for (LagSpike spike : open.values()) {
            Instant now = clock.now();
            int length = Math.max(0, (int) Duration.between(spike.start(), now).getSeconds());
            mergeInto(
                    result,
                    new LagSpike(
                            spike.world(),
                            spike.start(),
                            now.isBefore(spike.start()) ? spike.start() : now,
                            length,
                            spike.lowestTps(),
                            spike.worstTickMillis(),
                            spike.players(),
                            spike.entities(),
                            spike.during()));
        }
        result.sort(Comparator.comparing(LagSpike::start).reversed());
        return result;
    }

    public boolean historyOn() {
        return settings.historyOn();
    }

    private String spikeDuring() {
        String result = "";
        if (activity.backupRunning()) {
            result = "backup";
        }
        if (activity.restartCountdown()) {
            result = result.isEmpty() ? "restart" : result + ",restart";
        }
        if (activity.slowdownActive()) {
            result = result.isEmpty() ? "slowdown" : result + ",slowdown";
        }
        return result;
    }
}
