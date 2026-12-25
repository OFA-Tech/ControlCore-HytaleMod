package net.ofatech.controlcore.infrastructure.platforms.hytale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class OnceLaterTest {

    private final OnceLater once = new OnceLater();
    private final List<Runnable> waiting = new ArrayList<>();
    private final AtomicInteger ran = new AtomicInteger();

    @Test
    void asksOnlyOnceWhileWaiting() {
        once.request(waiting::add, ran::incrementAndGet);
        once.request(waiting::add, ran::incrementAndGet);

        assertThat(waiting).hasSize(1);
    }

    @Test
    void workThatFailsOrHandsOnToAWorldThatDropsItDoesNotStopTheNextRequest() {
        once.request(waiting::add, () -> {
            throw new IllegalStateException("gone");
        });
        assertThatThrownBy(() -> waiting.getFirst().run()).isInstanceOf(IllegalStateException.class);

        once.request(waiting::add, () -> {});
        waiting.getLast().run();
        once.request(waiting::add, ran::incrementAndGet);

        assertThat(waiting).hasSize(3);
    }

    @Test
    void anExecutorThatRefusesDoesNotLeaveItWaitingForGood() {
        try {
            once.request(
                    work -> {
                        throw new IllegalStateException("closed");
                    },
                    ran::incrementAndGet);
        } catch (IllegalStateException expected) {
            // The caller hears it.
        }

        once.request(waiting::add, ran::incrementAndGet);

        assertThat(waiting).hasSize(1);
    }
}
