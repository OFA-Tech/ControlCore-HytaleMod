package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class HytaleCommandRunnerTest {

    private final RecordingLog log = new RecordingLog();

    @Test
    void aCommandThatFailsIsLoggedWithoutItsArguments() throws InterruptedException {
        try (HytaleCommandRunner runner = new HytaleCommandRunner(log)) {
            // Without a running server the command fails.
            runner.runAsServer("login s3cr3t");
            for (int wait = 0; wait < 500 && log.lines.isEmpty(); wait++) {
                Thread.sleep(10);
            }
        }

        assertThat(log.lines)
                .isNotEmpty()
                .noneMatch(line -> line.contains("s3cr3t"))
                .anyMatch(line -> line.contains("/login"));
    }

    @Test
    void theMessageOfTheExceptionIsNotLogged() throws InterruptedException {
        try (HytaleCommandRunner runner = new HytaleCommandRunner(log)) {
            runner.runInBackground("the test", () -> {
                throw new IllegalStateException("bad argument s3cr3t");
            });
            for (int wait = 0; wait < 500 && log.lines.isEmpty(); wait++) {
                Thread.sleep(10);
            }
        }

        assertThat(log.lines)
                .isNotEmpty()
                .noneMatch(line -> line.contains("s3cr3t"))
                .anyMatch(line -> line.contains("IllegalStateException"));
    }
}
