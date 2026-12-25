package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The settings a player keeps on Home. Get it from {@link HubApi#favourites()}.
 *
 * <p>Only registered settings can be favourites, not keys of the server's {@code config.json} and not key binds. They are
 * saved with the player. Every change publishes {@link net.ofatech.controlcore.domain.event.FavouritesChanged}.
 *
 * @since API 2.8.0
 */
public interface HubFavouritesApi {

    /**
     * The same API with one player's rights: every method is for the acting player themself, nobody else's. A refused
     * {@code add}, {@code remove} or {@code move} fails with {@code Hub.Forbidden}; a refused {@code of} answers an
     * empty list. Rights are checked at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     * @since API 2.14.0
     */
    HubFavouritesApi actingFor(PlayerId player);

    /**
     * A player's favourites, in the player's order.
     *
     * @param player the player
     * @return the setting ids; one that does not exist now, or that the player may not see now, is left out but kept
     */
    List<String> of(PlayerId player);

    /**
     * Adds a setting at the end. Does nothing if it is a favourite already.
     *
     * @param player the player
     * @param settingId the setting, for example {@code homes:max-homes}
     * @return success, or {@code Settings.InvalidId}, {@code Settings.UnknownSetting} if there is no such setting or the
     *     player may not see it, {@code Hub.TooManyFavourites} after 30, or {@code Saves.Protected} if the player's
     *     favourites cannot be saved now
     */
    Result<Void> add(PlayerId player, String settingId);

    /**
     * Removes a setting, also one that is left out of {@link #of}.
     *
     * @param player the player
     * @param settingId the setting
     * @return success, or {@code Settings.InvalidId}, {@code Hub.NotFavourite} or {@code Saves.Protected}
     */
    Result<Void> remove(PlayerId player, String settingId);

    /**
     * Moves a favourite to another place.
     *
     * @param player the player
     * @param settingId the setting
     * @param index its new place in {@link #of}, from 0; a number that is too low or too high means the start or the end
     * @return success, or {@code Settings.InvalidId}, {@code Hub.NotFavourite} or {@code Saves.Protected}
     */
    Result<Void> move(PlayerId player, String settingId, int index);
}
