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
}
