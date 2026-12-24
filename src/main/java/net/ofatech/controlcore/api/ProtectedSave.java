package net.ofatech.controlcore.api;

import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * A save that is left untouched, so nothing new is being kept in it.
 *
 * @param modId the mod it belongs to
 * @param save the file, with forward slashes, or the key of a player save
 * @param state why it is protected: {@code NEWER}, {@code UPGRADE_FAILED} or {@code UNREADABLE}
 * @param reason the same in words, for an admin
 * @param players the players it concerns, or empty for a file
 * @since API 2.7.0
 */
public record ProtectedSave(String modId, String save, Save.State state, Text reason, Set<PlayerId> players) {

    public ProtectedSave {
        players = Set.copyOf(players);
    }
}
