package net.ofatech.controlcore.application.automation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import net.ofatech.controlcore.fakes.FakeClock;
import net.ofatech.controlcore.fakes.FakeScheduler;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class SchedulerServiceTest {

    private final FakeScheduler scheduler = new FakeScheduler();
    private final RecordingLog log = new RecordingLog();
    private final SchedulerService timers = new SchedulerService(scheduler, new FakeClock(), log);

    @Test
    void aModTimerThatAlwaysFailsIsLoggedOnce() {
        timers.every(Duration.ofSeconds(1), () -> {
            throw new IllegalStateException("broken mod");
        });

        for (int i = 0; i < 3; i++) {
            scheduler.runAll();
        }

        assertThat(log.lines).singleElement().asString().startsWith("ERROR").contains("broken mod");
    }

    @Test
    void aThreadThatCannotStartDoesNotEndTheTimer() {
        AtomicInteger runs = new AtomicInteger();
        timers.every(Duration.ofSeconds(1), runs::incrementAndGet);
        scheduler.apartThrows = new OutOfMemoryError("no thread");

        assertThatThrownBy(scheduler::runAll).isInstanceOf(OutOfMemoryError.class);
        scheduler.runAll();

        assertThat(runs).hasValue(1);
    }

    @Test
    void aModTimerWithAFatalErrorIsLoggedOnceToo() {
        timers.every(Duration.ofSeconds(1), () -> {
            throw new InternalError("mod");
        });

        for (int i = 0; i < 3; i++) {
            scheduler.runAll();
        }

        assertThat(log.lines).singleElement().asString().startsWith("ERROR").contains("mod");
    }
}
