package net.ofatech.controlcore.infrastructure.platforms.hytale.server;

import com.hypixel.hytale.common.util.java.ManifestUtil;
import com.hypixel.hytale.metrics.metric.HistoricMetric;
import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.ports.system.ServerHealth;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldTasks;

public final class HytaleServerHealth implements ServerHealth {

    private static final long TEN_SECONDS = 10_000_000_000L;
    private static final long RECENT = 2 * TEN_SECONDS + TEN_SECONDS / 20;
    private static final long ONE_MINUTE = 60_000_000_000L;
    private final Map<World, WorldMetric> tickHistory = new ConcurrentHashMap<>();

    @Override
    public Machine machine() {
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        java.lang.management.OperatingSystemMXBean os = ManagementFactory.getOperatingSystemMXBean();
        double process = -1;
        double machine = -1;
        if (os instanceof com.sun.management.OperatingSystemMXBean detailed) {
            process = detailed.getProcessCpuLoad();
            machine = detailed.getCpuLoad();
        }
        return new Machine(
                System.getProperty("java.version", "?"),
                used / (1024 * 1024),
                runtime.maxMemory() / (1024 * 1024),
                os.getAvailableProcessors(),
                process,
                machine);
    }

    @Override
    public String gameVersion() {
        try {
            String version = ManifestUtil.getVersion();
            return version == null || version.isBlank() ? "?" : version;
        } catch (RuntimeException e) {
            return "?";
        }
    }

    @Override
    public Optional<Instant> bootedAt() {
        try {
            return Optional.ofNullable(HytaleServer.get().getBoot());
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    @Override
    public int playersOnline() {
        return Universe.get().getPlayerCount();
    }

    @Override
    public int maxPlayers() {
        return HytaleServer.get().getConfig().getMaxPlayers();
    }

    @Override
    public List<WorldHealth> worlds() {
        List<WorldHealth> worlds = new ArrayList<>();
        List<World> current = List.copyOf(Universe.get().getWorlds().values());
        tickHistory.keySet().retainAll(current);
        long now = System.nanoTime();
        for (World world : current) {
            WorldMetric wm = tickHistory.computeIfAbsent(world, ignored -> new WorldMetric());
            double tickMillis = -1;
            double worstTickMillis = -1;
            boolean submit;
            synchronized (wm) {
                submit = !wm.readOutstanding;
                if (submit) {
                    wm.readOutstanding = true;
                }
                tickMillis = wm.tickMillis;
                worstTickMillis = wm.worstTickMillis;
            }
            if (submit && !WorldTasks.run(world, () -> sample(world, wm, now))) {
                synchronized (wm) {
                    wm.readOutstanding = false;
                }
                tickHistory.remove(world);
            }
            int entities = -1;
            try {
                entities = world.getEntityStore().getStore().getEntityCount();
            } catch (RuntimeException e) {
                // A world that is closing or not started yet: the count is unknown.
            }
            worlds.add(new WorldHealth(
                    world.getName(),
                    world.getPlayerCount(),
                    world.getChunkStore().getLoadedChunksCount(),
                    world.getTps(),
                    tickMillis,
                    worstTickMillis,
                    world.isTicking(),
                    world.isPaused(),
                    entities));
        }
        worlds.sort(Comparator.comparing(WorldHealth::name));
        return worlds;
    }

    /** Reads one world's metric on that world's own thread and hands the values back to {@link #worlds()}. */
    private static void sample(World world, WorldMetric wm, long now) {
        HistoricMetric metric;
        try {
            metric = world.getBufferedTickLengthMetricSet();
        } catch (RuntimeException e) {
            synchronized (wm) {
                wm.readOutstanding = false;
            }
            return;
        }
        double tick = -1;
        double worst = -1;
        try {
            long[] periods = metric.getPeriodsNanos();
            if (periods.length > 0) {
                int best = 0;
                for (int index = 1; index < periods.length; index++) {
                    if (Math.abs(periods[index] - TEN_SECONDS) < Math.abs(periods[best] - TEN_SECONDS)) {
                        best = index;
                    }
                }
                tick = tickMillis(metric, best);
                for (int period = 0; period < periods.length; period++) {
                    if (periods[period] == ONE_MINUTE) {
                        worst = worstRecentTickMillis(metric, period, now);
                        break;
                    }
                }
            }
        } finally {
            synchronized (wm) {
                wm.tickMillis = tick;
                wm.worstTickMillis = worst;
                wm.readOutstanding = false;
            }
        }
    }

    private static double tickMillis(HistoricMetric metric, int best) {
        try {
            double average = metric.getAverage(best);
            return Double.isFinite(average) && average > 0 ? average / 1_000_000.0 : -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** The last metric read for one world. */
    static final class WorldMetric {
        double tickMillis = -1;
        double worstTickMillis = -1;
        boolean readOutstanding;
    }

    /**
     * The slowest tick of the last 20 s, the lag history's sample period. A fixed window, not "since the last read":
     * automation and slowdown read the worlds too, and would otherwise use up ticks the history never saw.
     */
    static double worstRecentTickMillis(HistoricMetric metric, int period, long now) {
        long max = maxTickSince(metric.getTimestamps(period), metric.getValues(period), now - RECENT);
        return max > 0 ? max / 1_000_000.0 : -1;
    }

    static long maxTickSince(long[] timestamps, long[] values, long since) {
        long max = -1;
        for (int i = 0; i < timestamps.length; i++) {
            if (timestamps[i] != Long.MAX_VALUE && timestamps[i] > since) {
                max = Math.max(max, values[i]);
            }
        }
        return max;
    }
}
