package net.ofatech.controlcore.domain.model.hub;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;

/**
 * A card on the Home page of the hub.
 *
 * @param id the card's id with the mod in front, for example {@code vampires:blood}; kept in lower case
 * @param order lower comes first; ControlCore's own cards use -500 to -100
 * @param visibleTo who may see it, asked when Home is drawn and again on every click
 * @param card what it shows a player, asked again on every click. The id inside it is not used
 * @param onClick what its button does. The click has the button's id as the card gave it
 * @param place the place on Home it belongs to; empty for the other cards. Since API 2.27.0
 * @since API 2.8.0
 */
public record HomeCard(
        String id,
        int order,
        Predicate<PlayerId> visibleTo,
        Function<PlayerId, HubElement.Card> card,
        Function<HubClick, HubReply> onClick,
        Optional<Place> place) {

    /**
     * The places Home keeps for what a player looks for first.
     *
     * @since API 2.27.0
     */
    public enum Place {
        /** About the player who looks. */
        YOU,
        /** About where the player is. */
        WHERE,
        /** About other players. */
        PEOPLE
    }

    /** Checks the values. */
    public HomeCard {
        id = SettingId.of(id).toString();
        Guard.notNull(visibleTo, "visibleTo");
        Guard.notNull(card, "card");
        Guard.notNull(onClick, "onClick");
        Guard.notNull(place, "place");
    }

    /**
     * A card with no place of its own, as before API 2.27.0.
     *
     * @param id the card's id
     * @param order lower comes first
     * @param visibleTo who may see it
     * @param card what it shows a player
     * @param onClick what its button does
     */
    public HomeCard(
            String id,
            int order,
            Predicate<PlayerId> visibleTo,
            Function<PlayerId, HubElement.Card> card,
            Function<HubClick, HubReply> onClick) {
        this(id, order, visibleTo, card, onClick, Optional.empty());
    }

    /**
     * Makes a card that everyone may see and whose button does nothing.
     *
     * @param id the card's id, {@code modId:key}
     * @param card what it shows a player
     * @return the card
     */
    public static HomeCard of(String id, Function<PlayerId, HubElement.Card> card) {
        return new HomeCard(id, 0, player -> true, card, click -> HubReply.none());
    }

    /**
     * The same card at another place.
     *
     * @param changed lower comes first
     * @return the new card
     */
    public HomeCard withOrder(int changed) {
        return new HomeCard(id, changed, visibleTo, card, onClick, place);
    }

    /**
     * The same card for some players only.
     *
     * @param who who may see it
     * @return the new card
     */
    public HomeCard onlyFor(Predicate<PlayerId> who) {
        return new HomeCard(id, order, who, card, onClick, place);
    }

    /**
     * The same card with something to do when a player presses its button.
     *
     * @param action what the button does
     * @return the new card
     */
    public HomeCard onClick(Function<HubClick, HubReply> action) {
        return new HomeCard(id, order, visibleTo, card, action, place);
    }

    /**
     * The same card in one of Home's places.
     *
     * @param where the place
     * @return the new card
     * @since API 2.27.0
     */
    public HomeCard withPlace(Place where) {
        return new HomeCard(id, order, visibleTo, card, onClick, Optional.of(Guard.notNull(where, "where")));
    }
}
