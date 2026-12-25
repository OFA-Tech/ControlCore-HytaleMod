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
            failures.log(log, "Broken", a());
        }
        assertThat(log.lines).hasSize(1);
        nanos.addAndGet(TimeUnit.MINUTES.toNanos(1));
        failures.log(log, "Broken", a());
        assertThat(log.lines).last().asString().startsWith("WARN").contains("3 times");
        failures.log(log, "Broken", b());
        failures.succeeded();
        failures.log(log, "Broken", b());

        assertThat(log.lines).filteredOn(line -> line.startsWith("ERROR")).hasSize(2);
    }

    private static Throwable a() {
        return new IllegalStateException("a");
    }

    private static Throwable b() {
        return new IllegalArgumentException("b");
    }

    private long fullEntries() {
        return log.lines.stream().filter(line -> line.startsWith("ERROR")).count();
    }

    @Test
    void goodAndBadRunsInTurnAreNotLoggedInFullEveryTime() {
        for (int i = 0; i < 20; i++) {
            failures.log(log, "Broken", new IllegalStateException());
            failures.succeeded();
            nanos.addAndGet(TimeUnit.SECONDS.toNanos(10));
        }

        // At 0, 60, 120 and 180 seconds.
        assertThat(fullEntries()).isEqualTo(4);
    }

    @Test
    void twoKindsInTurnAreEachLoggedInFullOnce() {
        for (int i = 0; i < 10; i++) {
            failures.log(log, "Broken", new IllegalStateException());
            failures.log(log, "Broken", new IllegalArgumentException());
        }

        assertThat(fullEntries()).isEqualTo(2);
    }

    @Test
    void theKindsRememberedAreBounded() {
        Throwable[] kinds = {
            new IllegalStateException(), new IllegalArgumentException(), new NullPointerException(),
            new ArithmeticException(), new ClassCastException(), new NegativeArraySizeException(),
            new UnsupportedOperationException(), new SecurityException(), new ArrayStoreException(),
            new IndexOutOfBoundsException()
        };
        for (Throwable kind : kinds) {
            failures.log(log, "Broken", kind);
        }

        assertThat(fullEntries()).isEqualTo(8);
    }

    @Test
    void twoErrorsOfOneClassFromTwoPlacesDoNotHideEachOther() {
        failures.log(log, "Broken", new java.io.IOException("disk full"));
        failures.log(log, "Broken", new java.io.IOException("access denied"));

        assertThat(fullEntries()).isEqualTo(2);
    }
}
