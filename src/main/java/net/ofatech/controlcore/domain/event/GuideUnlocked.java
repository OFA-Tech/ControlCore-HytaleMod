package net.ofatech.controlcore.domain.event;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A player has a Guide unlock key they did not have. Told only for a real change, outside any ControlCore lock.
 *
 * @param player the player
 * @param key the key
 * @param entries the ids of the registered entries this key opens now; empty when none is registered
 * @since API 2.16.0
 */
public record GuideUnlocked(PlayerId player, String key, List<String> entries) implements DomainEvent {

    /** Keeps a copy of the list. */
    public GuideUnlocked {
        entries = List.copyOf(entries);
    }
}
