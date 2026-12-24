package net.ofatech.controlcore.domain.event;

import java.util.List;
import net.ofatech.controlcore.domain.model.hub.Shortcut;

/**
 * An admin or a mod added, changed or removed a shortcut on Home.
 *
 * @param shortcuts all shortcuts as they are now
 * @since API 2.8.0
 */
public record ShortcutsChanged(List<Shortcut> shortcuts) implements DomainEvent {

    /** Copies the list. */
    public ShortcutsChanged {
        shortcuts = List.copyOf(shortcuts);
    }
}
