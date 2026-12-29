package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.MenuColors;
import net.ofatech.controlcore.domain.model.hub.Theme;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The looks of ControlCore's pages, toasts and warnings. Get it from {@link ControlCoreApi#themes()}.
 *
 * <p>A player's look is their preference {@code controlcore:theme} and the server's default is the setting
 * {@code controlcore:default-theme}. To change them with one player's rights, use {@link SettingsApi}.
 *
 * @since API 2.8.0
 */
public interface ThemesApi {

    /**
     * The same API with one player's rights: {@link #choose} only for the acting player themself;
     * {@link #setServerDefault}, {@link #register} and {@link #unregister} for admins. A refused call that returns a
     * {@link Result} fails with {@code Themes.Forbidden}; a refused {@code unregister} does nothing. Rights are checked
     * at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     * @since API 2.14.0
     */
    ThemesApi actingFor(PlayerId player);

    /**
     * Adds a look. Do this while your mod is being set up: players' games load looks when they join.
     *
     * @param modId your mod's id
     * @param theme the look
     * @return nothing, or a failure: {@code Themes.TooLate} once the server has started, {@code Themes.Taken} if the id is in
     *     use, {@code Themes.IncompleteKit} if the kit lacks a name, {@code Themes.MissingPictures} if the kit names a
     *     picture that is not in the look's sprites
     */
    Result<Void> register(String modId, Theme theme);

    /**
     * Takes a mod's look off the list. Players who chose it get the server's default, and get it back if it returns.
     * ControlCore's own looks stay. If another mod has a look with the same id, it takes over while mods are being set up;
     * once the server has started it shows only after the next start, because Hytale would resend the files to players who
     * are online.
     *
     * @param id the look's id
     */
    void unregister(String id);

    /**
     * Every look that can be chosen.
     *
     * @return the looks, ControlCore's own first
     */
    List<Theme> all();

    /**
     * The look a player has now.
     *
     * @param player the player
     * @return their choice, or the server's default
     */
    Theme of(PlayerId player);

    /**
     * The menu colours a player sees, for a mod to paint its own pages with. A player with their own colours gets
     * those; everyone else gets the colours of their look, so one code path serves both. {@code ThemeChosen} is
     * sent when they change.
     *
     * @param player the player
     * @return the colours, already readable
     * @since 2.27.0
     */
    MenuColors colors(PlayerId player);

    /**
     * Chooses a look for a player.
     *
     * @param player the player
     * @param id the look's id
     * @return nothing, or a failure if there is no such look
     */
    Result<Void> choose(PlayerId player, String id);

    /**
     * The look of players who did not choose one.
     *
     * @return the look
     */
    Theme serverDefault();

    /**
     * Changes the look of players who did not choose one.
     *
     * @param id the look's id
     * @return nothing, or a failure if there is no such look
     */
    Result<Void> setServerDefault(String id);
}
