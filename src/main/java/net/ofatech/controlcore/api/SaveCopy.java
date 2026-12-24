package net.ofatech.controlcore.api;

import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A copy made before a save was upgraded.
 *
 * @param id names the copy in {@link SavesApi#deleteCopy}
 * @param modId the mod it belongs to
 * @param save the file, with forward slashes, or the key of a player save
 * @param version the save version the copy has
 * @param players the players it concerns, or empty for a file
 * @since API 2.7.0
 */
public record SaveCopy(String id, String modId, String save, int version, Set<PlayerId> players) {

    public SaveCopy {
        players = Set.copyOf(players);
    }
}
