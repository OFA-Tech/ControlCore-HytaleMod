package net.ofatech.controlcore.api;

import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A small text store per player for other mods, kept in ControlCore's {@code players.json} and saved every few
 * minutes and at shutdown. Values are kept apart by mod id, so mods don't overwrite each other by accident. That is
 * not a protection: any mod can pass another mod's id, so don't store secrets. ControlCore's own values are out of
 * reach. Store one value per feature (for example a JSON document), not one per field. Get it with
 * {@link ControlCoreApi#playerData()}.
 *
 * <pre>{@code
 * PlayerDataApi data = api.playerData();
 * data.put(playerId, "homes", "list", json);
 * Optional<String> saved = data.get(playerId, "homes", "list");
 * }</pre>
 *
 * @since API 2.6.0
 */
public interface PlayerDataApi {

    /**
     * Reads a value.
     *
     * @param player the player the value belongs to
     * @param modId your mod's id; must not be blank or contain {@code :}, and not be {@code controlcore} (spaces around
     *     it do not matter), which is ControlCore's own
     * @param key the value's name within your mod; must not be blank
     * @return the stored text, or empty if there is none
     * @throws DomainException if an argument is {@code null}, blank or {@code modId} contains {@code :}; also for
     *     the id {@code controlcore}, except in {@link #removeAll(String, PlayerId)}, which then does nothing
     */
    Optional<String> get(PlayerId player, String modId, String key);

    /**
     * Stores a value, replacing the one already there.
     *
     * @param player the player the value belongs to
     * @param modId your mod's id; must not be blank or contain {@code :}, and not be {@code controlcore} (spaces around
     *     it do not matter), which is ControlCore's own
     * @param key the value's name within your mod; must not be blank
     * @param value the text to store
     * @throws DomainException if an argument is {@code null}, blank or {@code modId} contains {@code :}; also for
     *     the id {@code controlcore}, except in {@link #removeAll(String, PlayerId)}, which then does nothing
     */
    void put(PlayerId player, String modId, String key, String value);

    /**
     * Lists the names of the values your mod stored for a player. Copies all players' data to do so, so don't call it
     * every tick.
     *
     * @param player the player the values belong to
     * @param modId your mod's id; must not be blank or contain {@code :}, and not be {@code controlcore} (spaces around
     *     it do not matter), which is ControlCore's own
     * @return the keys, without the mod's id; empty if there are none
     * @throws DomainException if an argument is {@code null}, blank or {@code modId} contains {@code :}; also for
     *     the id {@code controlcore}, except in {@link #removeAll(String, PlayerId)}, which then does nothing
     */
    Set<String> keys(PlayerId player, String modId);

    /**
     * Removes a value; does nothing if there is none.
     *
     * @param player the player the value belongs to
     * @param modId your mod's id; must not be blank or contain {@code :}, and not be {@code controlcore} (spaces around
     *     it do not matter), which is ControlCore's own
     * @param key the value's name within your mod; must not be blank
     * @throws DomainException if an argument is {@code null}, blank or {@code modId} contains {@code :}; also for
     *     the id {@code controlcore}, except in {@link #removeAll(String, PlayerId)}, which then does nothing
     */
    void remove(PlayerId player, String modId, String key);

    /**
     * Erases what one mod stored here for a player, with that mod's save copies and damaged values, and saves at once.
     * Other mods' values and ControlCore's own stay. A mod that still holds the player's data in memory can write it
     * again, so do this while the player is offline.
     *
     * <p>With the id {@code controlcore} (spaces around it do not matter) nothing is erased and one warning goes to the
     * log: those values are ControlCore's own (the Guide's unlocks and bookmarks, the favourites, the waiting list) and
     * no mod may erase them.
     *
     * @param modId your mod's id; must not be blank or contain {@code :}
     * @param player the player whose values to erase
     * @throws DomainException if an argument is {@code null}, blank or {@code modId} contains {@code :}
     * @since API 2.14.0
     */
    void removeAll(String modId, PlayerId player);

    /**
     * Erases everything all mods stored here for a player, for example when the player asks for it, and saves at once.
     * ControlCore's own values (mutes, playtime, death rule, ignore list) stay, and so do its own saves with their
     * copies and damaged values: the Guide's unlocks and bookmarks, the favourites and the waiting list. A mod that
     * still holds the player's data in memory can write it again, so do this while the player is offline.
     *
     * @param player the player whose values to erase
     * @throws DomainException if {@code player} is {@code null}
     * @deprecated this erases <b>every mod's</b> data for the player, not only yours. Use
     *     {@link #removeAll(String, PlayerId)} with your mod's id.
     */
    @Deprecated(since = "API 2.14.0")
    void removeAll(PlayerId player);
}
