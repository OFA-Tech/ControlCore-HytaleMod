package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class InboundPacketHooksTest {

    private final RecordingLog log = new RecordingLog();

    @Test
    void aFailingKeyReadBlocksNothingAndDoesNotPutWhatWasTypedInTheLog() {
        boolean blocked = InboundPacketHooks.quietly(
                () -> {
                    throw new IllegalStateException("cannot take hunter2");
                },
                "Could not read key input of ",
                () -> "Bob",
                log);

        assertThat(blocked).isFalse();
        assertThat(log.lines).hasSize(1).allMatch(line -> line.contains("Bob") && !line.contains("hunter2"));
    }

    @Test
    void aKeyReadThatWorksKeepsItsAnswerAndLogsNothing() {
        assertThat(InboundPacketHooks.quietly(() -> true, "x", () -> "Bob", log))
                .isTrue();
        assertThat(log.lines).isEmpty();
    }
}
