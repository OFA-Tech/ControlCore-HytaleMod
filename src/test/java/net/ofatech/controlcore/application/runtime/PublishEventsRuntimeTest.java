package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PublishEventsRuntimeTest extends RuntimeTestBase {

    private final List<DomainEvent> heard = new ArrayList<>();
    private ControlCoreEvents events;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        events = ControlCoreApi.get().events();
        events.subscribe(DomainEvent.class, heard::add);
    }

    @Test
    void aModsEventReachesEveryListener() {
        Eclipse event = new Eclipse("default");

        assertThat(events.publish(event)).isSameAs(event);
        assertThat(heard).containsExactly(event);
    }

    @Test
    void aModCannotFakeOneOfControlCoresOwnEvents() {
        PlayerJoined fake = new PlayerJoined(platform.players.join("Admin"));
        heard.clear();

        assertThatThrownBy(() -> events.publish(fake))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PlayerJoined");
        assertThat(heard).isEmpty();
    }

    private record Eclipse(String world) implements DomainEvent {}
}
