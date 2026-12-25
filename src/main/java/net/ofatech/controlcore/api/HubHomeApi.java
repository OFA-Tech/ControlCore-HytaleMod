package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HomeCard;

/**
 * The cards on the Home page. Get it from {@link HubApi#home()}.
 *
 * <p>ControlCore's own cards are {@code controlcore:players-online}, {@code controlcore:last-backup},
 * {@code controlcore:server-health}, {@code controlcore:pending-restarts} and {@code controlcore:maintenance-mode}. Each
 * is only shown to players with the right for it.
 *
 * @since API 2.8.0
 */
public interface HubHomeApi {

    /**
     * The same API with one player's rights: {@link #register} and {@link #unregister} are for admins; {@link #visibleTo}
     * is for the acting player themself, or for admins. A refused {@code visibleTo} answers an empty list, a refused
     * {@code unregister} does nothing and a refused {@code register} gives a {@link Subscription} that does nothing.
     * Rights are checked at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     * @since API 2.14.0
     */
    HubHomeApi actingFor(PlayerId player);

    /**
     * Adds a card. The same mod adding the same id again replaces its card, which is also how to move one. When two mods
     * add the same id, the higher priority wins, then the mod id that comes first in the alphabet, and admins see the
     * clash on the Health tab. ControlCore's own cards have priority 0.
     *
     * @param modId the mod that adds it
     * @param priority the higher one wins; use 0 unless the card is meant to replace another mod's
     * @param card the card
     * @return close it to take the card out again
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the mod id is blank or the card is {@code null}
     */
    Subscription register(String modId, int priority, HomeCard card);

    /**
     * Takes a mod's card out again. Does nothing if that mod has no such card.
     *
     * @param modId the mod that added it
     * @param cardId the card's id
     */
    void unregister(String modId, String cardId);

    /**
     * The cards a player may see now.
     *
     * @param player the player
     * @return the cards in the order Home shows them
     */
    List<HomeCard> visibleTo(PlayerId player);
}
