package net.ofatech.controlcore.infrastructure.platforms.hytale.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.ofatech.controlcore.domain.ports.command.Reply;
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

    @Test
    void aLaterAnswerIsSentWhenItComesAndAFailedOneIsSaidWithoutItsMessage() {
        var sent = new java.util.ArrayList<String>();
        var answer = new java.util.concurrent.CompletableFuture<String>();
        var done = SpecCommand.later(Reply.later(answer), "x", log, sent::add, () -> sent.add("failed"));

        assertThat(sent).isEmpty();
        assertThat(done).isNotDone();
        answer.complete("ready");
        SpecCommand.later(
                        Reply.later(java.util.concurrent.CompletableFuture.failedFuture(
                                new IllegalStateException("value s3cr3t"))),
                        "x",
                        log,
                        sent::add,
                        () -> sent.add("failed"))
                .join();

        assertThat(done).isDone();
        assertThat(sent).containsExactly("ready", "failed");
        assertThat(log.lines).hasSize(1).noneMatch(line -> line.contains("s3cr3t"));
    }

    private static <T> T sneaky(Throwable thrown) {
        if (thrown instanceof Error error) {
            throw error;
        }
        throw (RuntimeException) thrown;
    }
}
