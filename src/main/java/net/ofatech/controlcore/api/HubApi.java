package net.ofatech.controlcore.api;

import java.util.Optional;
import java.util.concurrent.CompletionStage;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The hub: the panel with the side menu that every player can open. Get it from {@link ControlCoreApi#hub()}.
 *
 * <p>ControlCore's own pages have the ids {@code controlcore:home}, {@code controlcore:server-configs}, {@code controlcore:players},
 * {@code controlcore:mod-settings}, {@code controlcore:player-prefs}, {@code controlcore:keymaps}, {@code controlcore:mods},
 * {@code controlcore:permissions}, {@code controlcore:history}, {@code controlcore:health} and
 * {@code controlcore:automation}. {@link net.ofatech.controlcore.domain.event.HubPageOpened} and
 * {@link net.ofatech.controlcore.domain.event.HubPageClosed} tell when a player opens or leaves one.
 *
 * @since API 2.8.0
 */
public interface HubApi {

    /**
     * The same API with one player's rights: {@link #open}, {@link #refresh}, {@link #close} and {@link #openPage} work
     * for the acting player themself, and for another player only for admins. A refused call fails with
     * {@code Hub.Forbidden} ({@code openPage} answers empty). The sections you get from it ({@link #pages()},
     * {@link #extensions()}, {@link #home()}, {@link #profile()}, {@link #favourites()}, {@link #waiting()} and
     * {@link #tracking()}) act for that player too. Rights are checked at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     * @since API 2.14.0
     */
    HubApi actingFor(PlayerId player);

    /**
     * Opens a page for a player, with that player's own rights.
     *
     * @param player the online player who sees the page
     * @param pageId the page's id, for example {@code controlcore:mods}; case does not matter
     * @return success, or an error such as {@code Hub.UnknownPage} (also for a page the player may not see) or
     *     {@code ControlPanel.PlayerNotFound}
     */
    Result<Void> open(PlayerId player, String pageId);

    /**
     * Answers a click later, for work that cannot finish inside the click handler. Call it from that handler with
     * the click it was given.
     *
     * @param click the click being handled
     * @param answer the reply, which may complete on any thread
     * @since API 2.26.0
     */
    void later(HubClick click, CompletionStage<HubReply> answer);

    /**
     * Draws the open page again with the latest values. Text the player typed but did not save is lost.
     *
     * @param player the player
     * @return success, or {@code Hub.NotOpen}
     */
    Result<Void> refresh(PlayerId player);

    /**
     * Closes the hub for a player.
     *
     * @param player the player
     * @return success, or {@code Hub.NotOpen}
     */
    Result<Void> close(PlayerId player);

    /**
     * The page a player has open.
     *
     * @param player the player
     * @return the page's id; empty if the hub is not open
     */
    Optional<String> openPage(PlayerId player);

    /**
     * The pages that mods add.
     *
     * @return the pages API
     */
    HubPagesApi pages();

    /**
     * What mods change on pages that are not their own.
     *
     * @return the extensions API
     */
    HubExtensionsApi extensions();

    /**
     * The cards on Home.
     *
     * @return the Home API
     */
    HubHomeApi home();

    /**
     * What mods show about a player on the Details page.
     *
     * @return the profile API
     */
    HubProfileApi profile();

    /**
     * The command buttons that admins have on Home.
     *
     * @return the shortcuts API
     */
    HubShortcutsApi shortcuts();

    /**
     * The settings that each player keeps on Home.
     *
     * @return the favourites API
     */
    HubFavouritesApi favourites();

    /**
     * What waits for a player's answer.
     *
     * @return the waiting API
     */
    HubWaitingApi waiting();

    /**
     * The one goal each player keeps on their screen.
     *
     * @return the tracking API
     * @since API 2.13.0
     */
    HubTrackingApi tracking();

    /**
     * What is about to happen, shown on every player's Home.
     *
     * @return the "Coming up" API
     * @since API 2.15.0
     */
    HubUpcomingApi upcoming();
}
