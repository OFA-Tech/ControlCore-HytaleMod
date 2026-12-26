package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Upcoming;
import net.ofatech.controlcore.domain.result.Result;

/**
 * "Coming up": what is about to happen, on every player's Home, soonest first. Get it from {@link HubApi#upcoming()}.
 *
 * <p>ControlCore keeps the entries in memory and calls no mod code to draw them, so a slow or broken mod cannot hold up
 * Home. They are gone after a restart: post them again when your mod starts. An entry goes away when its time has
 * passed. ControlCore adds its own restart countdown and the time maintenance mode turns itself off.
 *
 * @since API 2.15.0
 */
public interface HubUpcomingApi {

    /** The most entries one mod may have for everyone, and the most for each player. */
    int LIMIT = 50;

    /**
     * The same API with one player's rights: {@link #of} is for the acting player themself; {@link #post} and
     * {@link #withdraw} are for admins. A refused call that returns a {@link Result} fails with
     * {@code Hub.Forbidden}, a refused {@code of} answers an empty list and a refused {@code withdraw} does nothing.
     * Rights are checked at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     */
    HubUpcomingApi actingFor(PlayerId player);

    /**
     * Shows an entry to every player, or replaces the one with the same id.
     *
     * @param entry the entry
     * @return success, {@code Upcoming.Past} if its time has already passed, or {@code Upcoming.TooMany} if the mod
     *     already has {@link #LIMIT} entries for everyone
     */
    Result<Void> post(Upcoming entry);

    /**
     * Shows an entry to one player, or replaces that player's entry with the same id.
     *
     * @param player the player
     * @param entry the entry
     * @return success, {@code Upcoming.Past} if its time has already passed, or {@code Upcoming.TooMany} if the mod
     *     already has {@link #LIMIT} entries for that player
     */
    Result<Void> post(PlayerId player, Upcoming entry);

    /**
     * Takes back an entry for everyone. Does nothing if it is not there.
     *
     * @param id the entry's id
     */
    void withdraw(String id);

    /**
     * Takes back an entry for one player. Does nothing if it is not there.
     *
     * @param player the player
     * @param id the entry's id
     */
    void withdraw(PlayerId player, String id);

    /**
     * What a player sees: the entries for everyone, ControlCore's own and the player's, whose time has not passed.
     *
     * @param player the player
     * @return the entries, soonest first
     */
    List<Upcoming> of(PlayerId player);
}
