package net.ofatech.controlcore.domain.model.history;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * What another mod put into History.
 *
 * @param modId the mod that recorded it, such as {@code OFATech:MultiversalTale}
 * @param what what happened, shown in the reader's language
 * @param adminOnly whether only admins may see it
 * @param undo what the mod needs to undo it, never shown to anybody; empty if it can't be undone
 * @since API 2.11.0
 */
public record ModEntry(String modId, Text what, boolean adminOnly, Optional<String> undo) {

    public ModEntry {
        Guard.notBlank(modId, "modId");
        Guard.notNull(what, "what");
        undo = undo == null ? Optional.empty() : undo;
    }

    /** An entry that can't be undone. */
    public ModEntry(String modId, Text what, boolean adminOnly) {
        this(modId, what, adminOnly, Optional.empty());
    }
}
