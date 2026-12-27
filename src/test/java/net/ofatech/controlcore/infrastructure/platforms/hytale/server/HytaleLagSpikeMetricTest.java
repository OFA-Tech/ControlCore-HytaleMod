package net.ofatech.controlcore.infrastructure.platforms.hytale.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.metrics.metric.HistoricMetric;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class HytaleLagSpikeMetricTest {
    @Test
    void onlyNewTicksCountThroughWrapAndFiller() {
        HistoricMetric metric = HistoricMetric.builder(1, TimeUnit.SECONDS)
                .addPeriod(3, TimeUnit.SECONDS)
                .addPeriod(5, TimeUnit.SECONDS)
                .build();
        for (int second = 1; second <= 7; second++) {
            metric.add(TimeUnit.SECONDS.toNanos(second), second <= 5 ? 500 : second);
        }
        long[] times = metric.getTimestamps(0);
        assertThat(times).containsExactly(4_000_000_000L, 5_000_000_000L, 6_000_000_000L, 7_000_000_000L);
        assertThat(HytaleServerHealth.maxTickSince(times, metric.getValues(0), 5_000_000_000L))
                .isEqualTo(7);
        assertThat(HytaleServerHealth.maxTickSince(new long[] {Long.MAX_VALUE, 6}, new long[] {500, 9}, 5))
                .isEqualTo(9);
        assertThat(HytaleServerHealth.maxTickSince(times, metric.getValues(0), 7_000_000_000L))
                .isEqualTo(-1);
    }

    @Test
    void aSecondReaderStillSeesTheSameSlowTick() {
        HistoricMetric metric = HistoricMetric.builder(1, TimeUnit.SECONDS)
                .addPeriod(3, TimeUnit.SECONDS)
                .build();
        long now = 100_000_000_000L;
        metric.add(now - 5_000_000_000L, 500);
        HytaleServerHealth.worstRecentTickMillis(metric, 0, now);
        assertThat(HytaleServerHealth.worstRecentTickMillis(metric, 0, now + 1_000_000_000L))
                .isEqualTo(500.0 / 1_000_000.0);
    }

    @Test
    void longMaxValueFillersAreIgnored() {
        assertThat(HytaleServerHealth.maxTickSince(
                        new long[] {Long.MAX_VALUE, 6_000_000_000L, Long.MAX_VALUE, 7_000_000_000L},
                        new long[] {500, 9, 700, 11},
                        5_000_000_000L))
                .isEqualTo(11);
    }

    @Test
    void firstReadIgnoresTicksOlderThanTwentySeconds() {
        HistoricMetric metric = HistoricMetric.builder(1, TimeUnit.SECONDS)
                .addPeriod(3, TimeUnit.SECONDS)
                .build();
        long now = 100_000_000_000L;
        metric.add(now - 30_000_000_000L, 900); // older than 20 s: must not count
        metric.add(now - 10_000_000_000L, 500); // within 20 s: counts
        assertThat(HytaleServerHealth.worstRecentTickMillis(metric, 0, now)).isEqualTo(500.0 / 1_000_000.0);
    }

    @Test
    void onlyEntriesNewerThanTheLastTimestampCount() {
        // The entry exactly at `since` (2 s, 999) must not count; only 3 s (300) is newer.
        assertThat(HytaleServerHealth.maxTickSince(
                        new long[] {1_000_000_000L, 2_000_000_000L, 3_000_000_000L},
                        new long[] {100, 999, 300},
                        2_000_000_000L))
                .isEqualTo(300);
    }

    @Test
    void allLongMaxValueFillersMeanNoTick() {
        assertThat(HytaleServerHealth.maxTickSince(
                        new long[] {Long.MAX_VALUE, Long.MAX_VALUE}, new long[] {100, 200}, 0))
                .isEqualTo(-1);
    }

    @Test
    void aReplacedMetricReportsOnlyItsOwnRecentTicks() {
        HistoricMetric first = HistoricMetric.builder(1, TimeUnit.SECONDS)
                .addPeriod(3, TimeUnit.SECONDS)
                .build();
        long now = 100_000_000_000L;
        first.add(now - 5_000_000_000L, 500);
        assertThat(HytaleServerHealth.worstRecentTickMillis(first, 0, now)).isEqualTo(500.0 / 1_000_000.0);

        HistoricMetric second = HistoricMetric.builder(1, TimeUnit.SECONDS)
                .addPeriod(3, TimeUnit.SECONDS)
                .build();
        second.add(now - 30_000_000_000L, 900); // older than 20 s: too old to count
        assertThat(HytaleServerHealth.worstRecentTickMillis(second, 0, now)).isEqualTo(-1);
    }
}
