package net.ofatech.controlcore.infrastructure.platforms.hytale.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.PlayerEnteredWorld;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import org.junit.jupiter.api.Test;

class HytaleGameEventsTest {

    private final List<DomainEvent> published = new ArrayList<>();
    private final PlayerInfo bob = new PlayerInfo(new PlayerId(java.util.UUID.randomUUID()), "Bob");
    private final EventPublisher publisher = new EventPublisher() {
        @Override
        public <E extends DomainEvent> E publish(E event) {
            published.add(event);
            return event;
        }
    };
    private final Object first = new Object();
    private final Object second = new Object();
    private final HytaleGameEvents.Connections connections = new HytaleGameEvents.Connections();

    @Test
    void aLateLeaveOfAnEarlierConnectionIsNotPublished() {
        connections.left(publisher, bob, first, second);

        assertThat(published).isEmpty();
    }

    @Test
    void aLeaveOfThePresentConnectionOrOfNobodyPresentIsPublished() {
        connections.left(publisher, bob, first, first);
        connections.left(publisher, bob, first, null);

        assertThat(published).containsExactly(new PlayerLeft(bob), new PlayerLeft(bob));
    }

    @Test
    void aJoinHandledAfterItsOwnLeaveIsNotPublished() {
        connections.left(publisher, bob, first, first);
        connections.joined(publisher, bob, first);
        connections.joined(publisher, bob, second);

        assertThat(published).containsExactly(new PlayerLeft(bob), new PlayerJoined(bob));
    }

    @Test
    void aWorldEnteredAfterTheLeaveIsNotPublished() {
        connections.left(publisher, bob, first, first);
        connections.entered(publisher, bob, "w", first);
        connections.entered(publisher, bob, "w", second);

        assertThat(published).containsExactly(new PlayerLeft(bob), new PlayerEnteredWorld(bob, "w"));
    }
}
