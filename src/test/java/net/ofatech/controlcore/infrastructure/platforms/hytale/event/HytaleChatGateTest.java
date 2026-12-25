package net.ofatech.controlcore.infrastructure.platforms.hytale.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class HytaleChatGateTest {

    @Test
    void oneListenerWhoseCheckFailsDoesNotDecideForTheOthers() {
        var failures = new ArrayList<RuntimeException>();

        var kept = HytaleChatGate.keeping(
                List.of("hears", "broken", "ignores"),
                listener -> {
                    if (listener.equals("broken")) {
                        throw new IllegalStateException();
                    }
                    return listener.equals("hears");
                },
                failures::add);

        assertThat(kept).containsExactly("hears", "broken");
        assertThat(failures).hasSize(1);
    }
}
