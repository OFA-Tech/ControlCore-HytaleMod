package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.ProfileFacts;
import net.ofatech.controlcore.domain.result.Result;

/**
 * What mods show about a player on the Details page. Get it from {@link HubApi#profile()}.
 *
 * <p>Only players who may open Details see it, and that is checked again on every click. The page of one player has the id
 * {@code controlcore:profile/<uuid>}.
 *
 * @since API 2.8.0
 */
public interface HubProfileApi {

    /**
     * The same API with one player's rights: {@link #register} and {@link #unregister} are for admins, and
     * {@link #content} only when the viewer is the acting player themself (who must also be one who may open Details). A
     * refused {@code content} fails with {@code Hub.Forbidden}, a refused {@code unregister} does nothing and a refused
     * {@code register} gives a {@link Subscription} that does nothing. Rights are checked at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     * @since API 2.14.0
     */
    HubProfileApi actingFor(PlayerId player);

    /**
     * Adds facts and buttons. The same mod adding the same id again replaces them. When two mods add the same id, the
     * higher priority wins, then the mod id that comes first in the alphabet, and admins see the clash on the Health tab.
     *
     * @param modId the mod that adds them
     * @param priority the higher one wins; use 0 unless they are meant to replace another mod's
     * @param facts what to show
     * @return close it to take them out again
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the mod id is blank or {@code facts} is
     *     {@code null}
     */
    Subscription register(String modId, int priority, ProfileFacts facts);

    /**
     * Takes a mod's facts out again. Does nothing if that mod has no such facts.
     *
     * @param modId the mod that added them
     * @param factsId their id
     */
    void unregister(String modId, String factsId);

    /**
     * What all mods show one player about another, in order.
     *
     * @param viewer the player who looks
     * @param shown the player it is about; may be offline
     * @return the elements, empty if there are none, or {@code Hub.UnknownPage} if the viewer may not open Details
     */
    Result<List<HubElement>> content(PlayerId viewer, PlayerId shown);
}
