package net.ofatech.controlcore.api;

import java.nio.file.Path;
import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Saves with a version number, upgraded safely. Get it from {@link ControlCoreApi#saves()}.
 *
 * @since API 2.7.0
 */
public interface SavesApi {

    /**
     * The same lists and deletion with one player's rights: only admins see or delete anything.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     */
    SavesApi actingFor(PlayerId player);

    /**
     * Opens a file. The same path always gives the same save.
     *
     * @param modId your mod's id, not {@code controlcore} (spaces around it do not matter), which is ControlCore's own
     * @param file the file
     * @param format its current version and upgrade steps
     * @return the save
     * @throws net.ofatech.controlcore.domain.guard.DomainException if an upgrade step is missing, or the file is
     *     already open with another version, or the id is {@code controlcore}
     */
    Save file(String modId, Path file, SaveFormat format);

    /**
     * Opens a player's value, the one {@link PlayerDataApi} keeps under the same mod id and key.
     *
     * @param player the player
     * @param modId your mod's id, not {@code controlcore} (spaces around it do not matter), which is ControlCore's own
     * @param key the value's key
     * @param format its current version and upgrade steps
     * @return the save
     * @throws net.ofatech.controlcore.domain.guard.DomainException if an upgrade step is missing, or the value is
     *     already open with another version, or the id is {@code controlcore}
     */
    Save player(PlayerId player, String modId, String key, SaveFormat format);

    /**
     * Every save opened since the server started that is protected, and ControlCore's own files that could not be
     * opened.
     *
     * @return the protected saves, players with the same problem on one line
     */
    List<ProtectedSave> protectedSaves();

    /**
     * Every save found damaged since the server started, ControlCore's own files included. A file is listed until the
     * server restarts, also after the mod saved again; a player save also leaves the list when the player's data is
     * erased.
     *
     * @return the damaged saves with where each was kept, players with the same one on one line
     */
    List<DamagedSave> damagedSaves();

    /**
     * The copies made before upgrades, of files opened since the server started and of all players.
     *
     * @return the copies, players with the same one on one line
     */
    List<SaveCopy> copies();

    /**
     * Deletes a copy for good, for all its players. A copy of ControlCore's own saves can only be deleted through
     * {@link #actingFor} an admin, as a mod's plain call is refused.
     *
     * @param id the copy's {@link SaveCopy#id()}
     * @return a message for the admin, or a failure with the code {@code Saves.UnknownCopy} if no listed copy has that
     *     id, or {@code Saves.Own} for a copy of ControlCore's own saves through a plain call
     */
    Result<String> deleteCopy(String id);
}
