package net.ofatech.controlcore.infrastructure.platforms.hytale.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class HytaleSchedulerTest {

    private final RecordingLog log = new RecordingLog();
    private final HytaleScheduler scheduler = new HytaleScheduler(null, log);

    // Hytale never runs a repeating task again after one run threw.
    @Test
    void anErrorInOneRunDoesNotEndARepeatingTask() {
        for (Throwable thrown : new Throwable[] {new StackOverflowError("deep"), new NoSuchMethodError("old mod")}) {
            Runnable safe = scheduler.safe(() -> {
                throw (Error) thrown;
            });

            assertThatCode(safe::run).doesNotThrowAnyException();
            assertThat(log.contains(thrown.getMessage())).isTrue();
        }
    }

    @Test
    void aModTaskThatRunsOutOfMemoryIsLoggedAndThrownOn() throws InterruptedException {
        var uncaught = new java.util.concurrent.LinkedBlockingQueue<Throwable>();
        var before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> uncaught.add(failure));
        try {
            scheduler.runApart(() -> {
                throw new OutOfMemoryError("full");
            });

            assertThat(uncaught.poll(5, java.util.concurrent.TimeUnit.SECONDS)).isInstanceOf(OutOfMemoryError.class);
            assertThat(log.contains("full")).isTrue();
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
        }
    }

    @Test
    void outOfMemoryIsNotSwallowed() {
        Runnable safe = scheduler.safe(() -> {
            throw new OutOfMemoryError("full");
        });

        assertThatThrownBy(safe::run).isInstanceOf(OutOfMemoryError.class);
    }
}
