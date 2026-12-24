package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * An entry that more than one mod registered.
 *
 * @param tableId the table, for example {@code helixcore:races}
 * @param tableName the table's name for admins
 * @param entryId the entry
 * @param winner the mod whose entry is used
 * @param losers the other mods, the next in line first
 * @since API 2.7.0
 */
public record Clash(String tableId, Text tableName, String entryId, Contender winner, List<Contender> losers) {

    public Clash {
        losers = List.copyOf(losers);
    }

    /**
     * One mod's claim on the entry. The higher priority wins; with the same one, the mod id that comes first in the
     * alphabet.
     *
     * @param modId the mod
     * @param priority the priority it registered with
     */
    public record Contender(String modId, int priority) {}
}
