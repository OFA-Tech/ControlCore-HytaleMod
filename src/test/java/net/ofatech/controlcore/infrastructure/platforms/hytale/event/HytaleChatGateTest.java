package net.ofatech.controlcore.infrastructure.platforms.hytale.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class HytaleChatGateTest {

    @Test
    void oneListenerWhoseCheckFailsDoesNotDecideForTheOthers() {
        var log = new RecordingLog();

        var kept = HytaleChatGate.keeping(
                List.of("hears", "broken", "ignores"),
                listener -> {
                    if (listener.equals("broken")) {
                        throw new IllegalStateException();
                    }
                    return listener.equals("hears");
                },
                log);

        assertThat(kept).containsExactly("hears", "broken");
        assertThat(log.lines).hasSize(1);
    }
}
