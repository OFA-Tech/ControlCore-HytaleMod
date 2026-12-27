package net.ofatech.controlcore.application.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import net.ofatech.controlcore.domain.model.health.LagSpike;
import net.ofatech.controlcore.domain.ports.system.ServerHealth.WorldHealth;
import org.junit.jupiter.api.Test;

final class LagSpikeRuleTest {

    private static final Instant T0 = Instant.parse("2026-12-27T00:00:00Z");

    @Test
    void a100MillisecondTickIsTenTps() {
        assertThat(LagSpikeRule.tps(100.0)).isEqualTo(10.0);
    }

    @Test
    void anUnknownTickIsNeverASpike() {
        WorldHealth unknownTps = world(-1, 1000.0);
        WorldHealth knownTpsUnknownTick = world(1000.0, -1);
        WorldHealth bothUnknown = world(-1, -1);
        assertThat(LagSpikeRule.tps(-1)).isEqualTo(-1);
        assertThat(LagSpikeRule.lagging(unknownTps, 15, 250)).isTrue();
        assertThat(LagSpikeRule.lagging(knownTpsUnknownTick, 15, 250)).isTrue();
        assertThat(LagSpikeRule.lagging(bothUnknown, 15, 250)).isFalse();
        assertThat(LagSpikeRule.lagging(world(-1, 100.0), 15, 250)).isFalse();
        assertThat(LagSpikeRule.lagging(world(50.0, -1), 15, 250)).isFalse();
    }

    @Test
    void tpsAndWorstTickAreJudgedSeparately() {
        assertThat(LagSpikeRule.lagging(world(100.0, 10.0), 15, 250)).isTrue();
        assertThat(LagSpikeRule.lagging(world(50.0, 100.0), 15, 250)).isFalse();
        assertThat(LagSpikeRule.lagging(world(50.0, 300.0), 15, 250)).isTrue();
        assertThat(LagSpikeRule.lagging(world(50.0, 300.0), 15, 2500)).isFalse();
        assertThat(LagSpikeRule.lagging(world(50.0, 300.0), 5, 250)).isTrue();
        assertThat(LagSpikeRule.lagging(world(1000.0 / 15, 250.0), 15, 250)).isFalse();
    }

    @Test
    void pausedNotTickingAndLowTargetWorldsAreNeverLagging() {
        assertThat(LagSpikeRule.lagging(new WorldHealth("default", 1, 10, 30, 100.0, 300.0, false, false, 1), 15, 250))
                .isFalse();
        assertThat(LagSpikeRule.lagging(new WorldHealth("default", 1, 10, 30, 100.0, 300.0, true, true, 1), 15, 250))
                .isFalse();
        assertThat(LagSpikeRule.lagging(new WorldHealth("default", 1, 10, 15, 100.0, 300.0, true, false, 1), 15, 250))
                .isFalse();
        assertThat(LagSpikeRule.lagging(new WorldHealth("default", 1, 10, 10, 100.0, 300.0, true, false, 1), 15, 250))
                .isFalse();
    }

    @Test
    void twoSpikesUnder60SecondsApartAreOneAndKeepTheWorseContext() {
        LagSpike first = new LagSpike("default", T0, T0.plusSeconds(20), 20, 12.0, 90.0, 3, 100, "backup");
        LagSpike second =
                new LagSpike("default", T0.plusSeconds(70), T0.plusSeconds(100), 30, 6.0, 190.0, 8, 900, "restart");
        assertThat(LagSpikeRule.SPIKE_GAP).isEqualTo(java.time.Duration.ofSeconds(60));

        LagSpike merged = LagSpikeRule.merge(first, second);

        assertThat(merged.start()).isEqualTo(first.start());
        assertThat(merged.end()).isEqualTo(second.end());
        assertThat(merged.lengthSeconds()).isEqualTo(100);
        assertThat(merged.lowestTps()).isEqualTo(6.0);
        assertThat(merged.worstTickMillis()).isEqualTo(190.0);
        assertThat(merged.players()).isEqualTo(8);
        assertThat(merged.entities()).isEqualTo(900);
        assertThat(merged.during()).isEqualTo("restart");
    }

    @Test
    void mergeKeepsTheEarlierWorseContext() {
        LagSpike first = new LagSpike("default", T0, T0.plusSeconds(20), 20, 6.0, 190.0, 2, 50, "backup");
        LagSpike second =
                new LagSpike("default", T0.plusSeconds(70), T0.plusSeconds(100), 30, 12.0, 90.0, 8, 900, "restart");

        LagSpike merged = LagSpikeRule.merge(first, second);

        assertThat(merged.players()).isEqualTo(2);
        assertThat(merged.entities()).isEqualTo(50);
        assertThat(merged.during()).isEqualTo("backup");
    }

    @Test
    void unknownValuesLoseAgainstKnownOnesInWorse() {
        LagSpike known = new LagSpike("default", T0, T0.plusSeconds(20), 20, 8.0, 150.0, 4, 100, "backup");
        LagSpike unknownTps = new LagSpike("default", T0, T0.plusSeconds(20), 20, -1, 150.0, 4, 100, "");
        LagSpike unknownTick = new LagSpike("default", T0, T0.plusSeconds(20), 20, 8.0, -1, 4, 100, "");
        LagSpike bothUnknown = new LagSpike("default", T0, T0.plusSeconds(20), 20, -1, -1, 4, 100, "");

        assertThat(LagSpikeRule.worse(unknownTps, known)).isFalse();
        assertThat(LagSpikeRule.worse(known, unknownTps)).isTrue();
        assertThat(LagSpikeRule.worse(unknownTick, known)).isFalse();
        assertThat(LagSpikeRule.worse(known, unknownTick)).isTrue();
        assertThat(LagSpikeRule.worse(bothUnknown, unknownTps)).isFalse();
        assertThat(LagSpikeRule.worse(unknownTps, bothUnknown)).isTrue();
        assertThat(LagSpikeRule.worse(known, bothUnknown)).isTrue();
    }

    @Test
    void mergeNeverStoresMinusOneWhenOneSideIsKnown() {
        LagSpike known = new LagSpike("default", T0, T0.plusSeconds(20), 20, 8.0, 150.0, 4, 100, "backup");
        LagSpike unknown = new LagSpike("default", T0.plusSeconds(70), T0.plusSeconds(100), 30, -1, -1, 9, 900, "");

        LagSpike merged = LagSpikeRule.merge(known, unknown);

        assertThat(merged.lowestTps()).isEqualTo(8.0);
        assertThat(merged.worstTickMillis()).isEqualTo(150.0);
        assertThat(merged.during()).isEqualTo("backup");
        assertThat(LagSpikeRule.merge(unknown, unknown).lowestTps()).isEqualTo(-1);
        assertThat(LagSpikeRule.merge(unknown, unknown).worstTickMillis()).isEqualTo(-1);
    }

    @Test
    void mergeHandlesAnOpenSpikeWithoutThrowing() {
        LagSpike open = new LagSpike("default", T0, null, 0, 8.0, 150.0, 4, 100, "backup");
        LagSpike closed = new LagSpike("default", T0.plusSeconds(20), T0.plusSeconds(40), 20, 6.0, 300.0, 8, 900, "");

        assertThat(LagSpikeRule.merge(open, closed).end()).isNull();
        assertThat(LagSpikeRule.merge(closed, open).end()).isNull();
        assertThat(LagSpikeRule.merge(open, open).end()).isNull();
    }

    @Test
    void spikesExactly60SecondsApartAreNotMergedAnd59SecondsAre() {
        LagSpike first = new LagSpike("default", T0, T0.plusSeconds(20), 20, 12.0, 90.0, 3, 100, "backup");
        LagSpike at59 = new LagSpike("default", T0.plusSeconds(79), T0.plusSeconds(100), 21, 10.0, 120.0, 3, 100, "");
        LagSpike at60 = new LagSpike("default", T0.plusSeconds(80), T0.plusSeconds(100), 20, 10.0, 120.0, 3, 100, "");
        assertThat(LagSpikeRule.withinGap(first.end(), at59.start())).isTrue();
        assertThat(LagSpikeRule.withinGap(first.end(), at60.start())).isFalse();
        assertThat(LagSpikeRule.merge(first, at59).start()).isEqualTo(T0);
    }

    private static WorldHealth world(double tickMillis, double worstTickMillis) {
        return new WorldHealth("default", 4, 10, 30, tickMillis, worstTickMillis, true, false, 100);
    }
}
