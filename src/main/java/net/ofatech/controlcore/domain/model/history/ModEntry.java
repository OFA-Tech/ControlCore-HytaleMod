package net.ofatech.controlcore.domain.model.history;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * What another mod put into History.
 *
 * @param modId the mod that recorded it, such as {@code OFATech:MultiversalTale}
 * @param what what happened, shown in the reader's language
 * @param adminOnly whether only admins may see it
 * @since API 2.11.0
 */
public record ModEntry(String modId, Text what, boolean adminOnly) {

    public ModEntry {
        Guard.notBlank(modId, "modId");
        Guard.notNull(what, "what");
    }
}
