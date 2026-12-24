package net.ofatech.controlcore.application.event;

import java.util.function.Consumer;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.Subscription;

/** The event bus as other mods get it: they can't send ControlCore's own events. */
public final class ModEvents implements ControlCoreEvents {

    private static final String OWN_EVENTS = DomainEvent.class.getPackageName();

    private final DomainEventBus bus;

    public ModEvents(DomainEventBus bus) {
        this.bus = bus;
    }

    @Override
    public <E extends DomainEvent> Subscription subscribe(Class<E> type, Consumer<? super E> listener) {
        return bus.subscribe(type, listener);
    }

    @Override
    public <E extends DomainEvent> E publish(E event) {
        if (event.getClass().getPackageName().equals(OWN_EVENTS)) {
            throw new IllegalArgumentException(
                    "Only ControlCore sends " + event.getClass().getSimpleName());
        }
        return bus.publish(event);
    }
}
