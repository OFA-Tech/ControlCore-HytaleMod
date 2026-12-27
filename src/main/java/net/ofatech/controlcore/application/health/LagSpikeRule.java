package net.ofatech.controlcore.application.health;

import java.time.Duration;
import java.time.Instant;
import net.ofatech.controlcore.domain.model.health.LagSpike;
import net.ofatech.controlcore.domain.ports.system.ServerHealth.WorldHealth;

/** The plain rule for whether one world sample is in a lag spike, and how to merge two. */
final class LagSpikeRule {

    static final Duration SPIKE_GAP = Duration.ofSeconds(60);

    private LagSpikeRule() {}

    /** A 100 ms average tick is 10 TPS. Unknown (non-positive) tick length is unknown, never a spike. */
    static double tps(double tickMillis) {
        return tickMillis > 0 && Double.isFinite(tickMillis) ? 1000.0 / tickMillis : -1;
    }

    static boolean lagging(WorldHealth world, int tpsLimit, int tickMillisLimit) {
        if (!world.ticking() || world.paused() || world.targetTps() <= tpsLimit) {
            return false;
        }
        double tick = world.tickMillis();
        boolean slowTps = tick > 0 && Double.isFinite(tick) && tick > 1000.0 / tpsLimit;
        double worst = world.worstTickMillis();
        boolean slowTick = worst > 0 && Double.isFinite(worst) && worst > tickMillisLimit;
        return slowTps || slowTick;
    }

    /** Two spikes under 60 seconds apart are one; 60 seconds or more are two. */
    static boolean withinGap(Instant previousEnd, Instant nextStart) {
        if (previousEnd == null || nextStart == null) {
            return false;
        }
        long gap = Duration.between(previousEnd, nextStart).getSeconds();
        return gap >= 0 && gap < SPIKE_GAP.getSeconds();
    }

    /** Unknown (-1) loses against any known value, and stays -1 only when both are unknown. */
    static boolean worse(LagSpike candidate, LagSpike existing) {
        int tps = Double.compare(knownOrMax(candidate.lowestTps()), knownOrMax(existing.lowestTps()));
        if (tps != 0) {
            return tps < 0;
        }
        return Double.compare(knownOrMin(candidate.worstTickMillis()), knownOrMin(existing.worstTickMillis())) > 0;
    }

    private static double knownOrMax(double value) {
        return value >= 0 ? value : Double.MAX_VALUE;
    }

    private static double knownOrMin(double value) {
        return value >= 0 ? value : -1;
    }

    /** Merges two spikes of the same world under 60 s apart, keeping the worse one's context. */
    static LagSpike merge(LagSpike first, LagSpike second) {
        Instant start = earliest(first.start(), second.start());
        Instant end = first.end() == null || second.end() == null ? null : latest(first.end(), second.end());
        double lowestTps = minKnown(first.lowestTps(), second.lowestTps());
        double worstTick = maxKnown(first.worstTickMillis(), second.worstTickMillis());
        LagSpike worst = worse(first, second) ? first : second;
        return new LagSpike(
                first.world(),
                start,
                end,
                end == null ? 0 : (int) Duration.between(start, end).getSeconds(),
                lowestTps,
                worstTick,
                worst.players(),
                worst.entities(),
                worst.during());
    }

    private static Instant earliest(Instant first, Instant second) {
        return first.isBefore(second) ? first : second;
    }

    private static Instant latest(Instant first, Instant second) {
        return first.isAfter(second) ? first : second;
    }

    private static double minKnown(double first, double second) {
        if (first < 0) {
            return second;
        }
        return second < 0 ? first : Math.min(first, second);
    }

    private static double maxKnown(double first, double second) {
        if (first < 0) {
            return second;
        }
        return second < 0 ? first : Math.max(first, second);
    }
}
