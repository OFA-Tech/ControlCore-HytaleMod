package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.protocol.packets.interface_.ChatMessage;
import java.util.concurrent.atomic.AtomicBoolean;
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

    @Test
    void unavailableChatObservationWarnsOnceOnlyWhileWatching() {
        var hooks = new InboundPacketHooks(log);
        var watching = new AtomicBoolean();
        var packet = new ChatMessage();
        packet.message = "/home private-text";
        hooks.observeAcceptedChat(watching::get, (player, chat) -> {
            throw new AssertionError("A replacement handler must not be observed");
        });
        hooks.observeChat(null, packet, false);
        assertThat(log.lines).isEmpty();

        watching.set(true);
        hooks.observeChat(null, packet, false);
        hooks.observeChat(null, packet, false);
        assertThat(log.lines)
                .singleElement()
                .asString()
                .contains("Command automation cannot observe typed commands")
                .doesNotContain("private-text");
    }
}
