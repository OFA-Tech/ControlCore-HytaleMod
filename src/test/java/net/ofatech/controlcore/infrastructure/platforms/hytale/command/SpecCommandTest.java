package net.ofatech.controlcore.infrastructure.platforms.hytale.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class SpecCommandTest {

    private final RecordingLog log = new RecordingLog();

    @Test
    void aCommandThatFailsInAnyWayIsAnsweredAndItsMessageIsNotLogged() {
        for (Throwable thrown : new Throwable[] {
            new IllegalStateException("value s3cr3t"),
            new NoSuchMethodError("value s3cr3t"),
            new AssertionError("value s3cr3t")
        }) {
            assertThat(SpecCommand.guarded("x", log, () -> sneaky(thrown))).isEmpty();
        }

        assertThat(log.lines).hasSize(3).noneMatch(line -> line.contains("s3cr3t"));
    }

    @Test
    void runningOutOfMemoryIsPassedOn() {
        assertThatThrownBy(() -> SpecCommand.guarded("x", log, () -> sneaky(new OutOfMemoryError("heap"))))
                .isInstanceOf(OutOfMemoryError.class);
    }

    private static <T> T sneaky(Throwable thrown) {
        if (thrown instanceof Error error) {
            throw error;
        }
        throw (RuntimeException) thrown;
    }
}
