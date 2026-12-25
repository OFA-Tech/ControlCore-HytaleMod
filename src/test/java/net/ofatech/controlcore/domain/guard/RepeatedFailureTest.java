package net.ofatech.controlcore.domain.guard;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class RepeatedFailureTest {

    private final AtomicLong nanos = new AtomicLong();
    private final RecordingLog log = new RecordingLog();
    private final RepeatedFailure failures = new RepeatedFailure(nanos::get);

    @Test
    void logsInFullOnceThenCountsOnceAMinuteAndStartsAgainAfterAGoodRun() {
        for (int i = 0; i < 3; i++) {
            failures.log(log, "Broken", new IllegalStateException("a"));
        }
        assertThat(log.lines).hasSize(1);
        nanos.addAndGet(TimeUnit.MINUTES.toNanos(1));
        failures.log(log, "Broken", new IllegalStateException("a"));
        assertThat(log.lines).last().asString().startsWith("WARN").contains("3 times");
        failures.log(log, "Broken", new IllegalArgumentException("b"));
        failures.succeeded();
        failures.log(log, "Broken", new IllegalArgumentException("b"));

        assertThat(log.lines).filteredOn(line -> line.startsWith("ERROR")).hasSize(3);
    }
}
