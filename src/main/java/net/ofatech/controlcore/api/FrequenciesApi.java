package net.ofatech.controlcore.api;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.frequency.Frequency;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Frequencies that teleporters, signals and storage of any mod can share. Get it with {@link
 * ControlCoreApi#frequencies()}. Range, cost and what is sent belong to the mod that uses one. Ask {@link #mayUse}
 * each time it is used, so a player loses a frequency as soon as it is made private.
 *
 * <p>The API acts with full rights. {@link #actingFor(PlayerId)} gives the same API with a player's rights: always use it
 * for something a player asked for. Without it, never show a private frequency's name or owner to another player. Every
 * change is in History, and {@link net.ofatech.controlcore.domain.event.FrequencyChanged} is sent after it.
 *
 * <p>Errors: {@code Frequencies.Unknown}, also for another player's private one, {@code Frequencies.Forbidden}, {@code
 * Frequencies.NameTaken}, {@code Frequencies.BadName}, {@code Frequencies.Limit}, {@code Frequencies.Unreadable}, and
 * those of {@link Save#write(String)}.
 *
 * @since API 2.10.0
 */
public interface FrequenciesApi {

    /**
     * The same API with one player's rights. Players change their own frequencies, admins all of them. A normal player
     * gets only public ones and their own, and asks only about themselves.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     */
    FrequenciesApi actingFor(PlayerId player);

    /**
     * Every frequency this API may see.
     *
     * @return the frequencies, the oldest first
     */
    List<Frequency> all();

    /**
     * The frequencies a player can use: public ones and their own, or all of them for an admin.
     *
     * @param player the player
     * @return those of them this API may see
     */
    List<Frequency> visibleTo(PlayerId player);

    /**
     * One frequency.
     *
     * @param id its id
     * @return the frequency, or empty if it was deleted, this API may not see it, or the file of frequencies cannot be
     *     read now. Empty can be temporary: keep the saved id in your block, show "no frequency" and ask again. Never
     *     erase it. No {@link net.ofatech.controlcore.domain.event.FrequencyChanged} is sent when the file cannot be read,
     *     so do not rely on it alone. When a locked file can be read again, it is sent for every frequency in it.
     */
    Optional<Frequency> find(String id);

    /**
     * Whether a player may use a frequency now.
     *
     * @param player the player
     * @param id the frequency's id
     * @return false if there is no such frequency, or it is private and the player is neither its owner nor an admin.
     *     Also false while the file of frequencies cannot be read, so never erase a saved id because of it
     */
    boolean mayUse(PlayerId player, String id);

    /**
     * Makes a frequency. A player has at most 32.
     *
     * @param owner its owner
     * @param name its name, up to {@value Frequency#MAX_NAME} letters, new for this owner without regard to capitals
     * @param isPublic whether everybody may use it
     * @return the frequency
     */
    Result<Frequency> create(PlayerId owner, String name, boolean isPublic);

    /**
     * Renames a frequency. Its id stays.
     *
     * @param id its id
     * @param name the new name
     * @return the frequency
     */
    Result<Frequency> rename(String id, String name);

    /**
     * Makes a frequency public or private.
     *
     * @param id its id
     * @param isPublic whether everybody may use it
     * @return the frequency
     */
    Result<Frequency> setPublic(String id, boolean isPublic);

    /**
     * Deletes a frequency. Its id is never used for another one; an admin can bring the
     * deleted one back from History.
     *
     * @param id its id
     * @return success, or why not
     */
    Result<Void> delete(String id);
}
