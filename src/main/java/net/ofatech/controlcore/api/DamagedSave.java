package net.ofatech.controlcore.api;

import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A save that was damaged, so it was kept under another name and started empty. New changes are being kept.
 *
 * @param modId the mod it belongs to
 * @param save the file, with forward slashes, or the key of a player save
 * @param keptAs where the damaged one is: a file, with forward slashes, or a key in the player's data in ControlCore's
 *     {@code players.json}
 * @param players the players it concerns, or empty for a file
 * @since API 2.7.0
 */
public record DamagedSave(String modId, String save, String keptAs, Set<PlayerId> players) {

    public DamagedSave {
        players = Set.copyOf(players);
    }
}
