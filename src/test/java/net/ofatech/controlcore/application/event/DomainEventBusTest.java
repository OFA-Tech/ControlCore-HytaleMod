package net.ofatech.controlcore.application.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class DomainEventBusTest {

    private final RecordingLog log = new RecordingLog();
    private final DomainEventBus bus = new DomainEventBus(log);
    private final List<DomainEvent> heard = new ArrayList<>();

    @Test
    void aListenerBuiltAgainstAnotherVersionDoesNotStopTheRest() {
        bus.subscribe(Eclipse.class, event -> {
            throw new NoSuchMethodError("gone");
        });
        bus.subscribe(Eclipse.class, heard::add);

        Eclipse event = new Eclipse("default");

        assertThat(bus.publish(event)).isSameAs(event);
        assertThat(heard).containsExactly(event);
    }

    @Test
    void theLogOfAFailedSettingListenerDoesNotQuoteItsMessage() {
        bus.subscribe(net.ofatech.controlcore.domain.event.SettingChanged.class, event -> {
            throw new IllegalArgumentException("cannot use s3cr3t");
        });

        bus.publish(new net.ofatech.controlcore.domain.event.SettingChanged(
                new net.ofatech.controlcore.domain.model.settings.SettingId("a", "b"),
                net.ofatech.controlcore.domain.model.settings.SettingScope.SERVER,
                java.util.Optional.empty(),
                "",
                "s3cr3t"));

        assertThat(log.contains("IllegalArgumentException")).isTrue();
        assertThat(log.contains("s3cr3t")).isFalse();
    }

    @Test
    void runningOutOfMemoryIsPassedOn() {
        bus.subscribe(Eclipse.class, event -> {
            throw new OutOfMemoryError("test");
        });

        assertThatThrownBy(() -> bus.publish(new Eclipse("default"))).isInstanceOf(OutOfMemoryError.class);
        assertThat(log.contains("OutOfMemoryError")).isTrue();
    }

    @Test
    void aListenerThatOverflowsDoesNotStopTheRest() {
        bus.subscribe(Eclipse.class, event -> {
            throw new StackOverflowError();
        });
        bus.subscribe(Eclipse.class, heard::add);

        bus.publish(new Eclipse("default"));

        assertThat(heard).hasSize(1);
        assertThat(log.contains("StackOverflowError")).isTrue();
    }

    private record Eclipse(String world) implements DomainEvent {}

    @Test
    void theLogOfAFailedServerConfigListenerDoesNotQuoteItsMessage() {
        bus.subscribe(net.ofatech.controlcore.domain.event.ServerConfigChanged.class, event -> {
            throw new IllegalArgumentException("cannot use s3cr3t");
        });

        bus.publish(new net.ofatech.controlcore.domain.event.ServerConfigChanged(
                new net.ofatech.controlcore.domain.model.settings.SettingId("a", "b"), "", "s3cr3t"));

        assertThat(log.contains("IllegalArgumentException")).isTrue();
        assertThat(log.contains("s3cr3t")).isFalse();
    }

    @Test
    void noFailedListenerIsQuoted() {
        bus.subscribe(Eclipse.class, event -> {
            throw new IllegalStateException("typed s3cr3t");
        });

        bus.publish(new Eclipse("default"));

        assertThat(log.contains("IllegalStateException")).isTrue();
        assertThat(log.contains("s3cr3t")).isFalse();
    }
}
