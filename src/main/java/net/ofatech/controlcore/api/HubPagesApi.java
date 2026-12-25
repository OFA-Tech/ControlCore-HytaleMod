package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The pages that mods add to the hub. A mod says what is on its page and ControlCore draws it. Get it from
 * {@link HubApi#pages()}.
 *
 * <p>Admins can hide, pin and move every page. Those are the server settings
 * {@code controlcore:hub-page.<mod>.<key>.enabled}, {@code .pinned} and {@code .order}. The methods here that change them
 * act with full rights, like the console.
 *
 * @since API 2.8.0
 */
public interface HubPagesApi {

    /**
     * The same API with one player's rights: {@link #register}, {@link #unregister}, {@link #setEnabled},
     * {@link #setPinned} and {@link #setOrder} are for admins; {@link #visibleTo} and {@link #content} are for the acting
     * player themself, or for admins. A refused call that returns a {@link Result} fails with {@code Hub.Forbidden}, a
     * refused {@code visibleTo} answers an empty list, and a refused {@code register} gives a {@link Subscription} that
     * does nothing. Changes are in History under the acting player. Rights are checked at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     * @since API 2.14.0
     */
    HubPagesApi actingFor(PlayerId player);

    /**
     * Adds a page. The same mod adding the same id again replaces its page. When two mods add the same id, the higher
     * priority wins, then the mod id that comes first in the alphabet, and admins see the clash on the Health tab.
     *
     * @param modId the mod that adds it
     * @param priority the higher one wins; use 0 unless the page is meant to replace another mod's
     * @param page the page
     * @return close it to take the page out again
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the mod id is blank or the page is {@code null}
     */
    Subscription register(String modId, int priority, HubPage page);

    /**
     * Takes a mod's page out again. Does nothing if that mod has no such page.
     *
     * @param modId the mod that added it
     * @param pageId the page's id
     */
    void unregister(String modId, String pageId);

    /**
     * Every page in use, the ones that admins hid included.
     *
     * @return the pages in menu order
     */
    List<HubPage> all();

    /**
     * The pages a player may see now.
     *
     * @param player the player
     * @return the pages in menu order
     */
    List<HubPage> visibleTo(PlayerId player);

    /**
     * What is on a page for a player now.
     *
     * @param player the player
     * @param pageId the page's id
     * @return the elements, {@code Hub.UnknownPage} (also for a page the player may not see) or
     *     {@code Hub.DuplicateElement} if the page uses an id twice
     */
    Result<List<HubElement>> content(PlayerId player, String pageId);

    /**
     * Whether a page is shown to the players it is for.
     *
     * @param pageId the page's id
     * @return {@code false} if an admin hid it or there is no such page
     */
    boolean isEnabled(String pageId);

    /**
     * Shows or hides a page for everyone.
     *
     * @param pageId the page's id
     * @param enabled {@code false} to hide it
     * @return success, or {@code Hub.UnknownPage}
     */
    Result<Void> setEnabled(String pageId, boolean enabled);

    /**
     * Whether a page has its own entry in the menu.
     *
     * @param pageId the page's id
     * @return {@code true} if it is pinned
     */
    boolean isPinned(String pageId);

    /**
     * Gives a page its own entry in the menu, or takes it away. Every page is in the Mod Hub either way.
     *
     * @param pageId the page's id
     * @param pinned {@code true} for its own entry
     * @return success, or {@code Hub.UnknownPage}
     */
    Result<Void> setPinned(String pageId, boolean pinned);

    /**
     * Moves a page.
     *
     * @param pageId the page's id
     * @param order lower comes first; replaces the order the mod gave
     * @return success, or {@code Hub.UnknownPage}
     */
    Result<Void> setOrder(String pageId, int order);
}
