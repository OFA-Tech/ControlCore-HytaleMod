package net.ofatech.controlcore.domain.model.hub;

import java.util.List;
import java.util.function.BiFunction;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;

/**
 * What a mod shows about a player, behind "From other mods" on that player's Details.
 *
 * @param id the id with the mod in front, for example {@code vampires:blood}; kept in lower case
 * @param order lower comes first
 * @param content what to show. The first player is the one who looks, the second the one shown, who may be offline. Asked
 *     when Details is drawn and again on every click; an empty list shows nothing
 * @param onClick what the buttons do. The click has the player who pressed; the player after it is the one shown
 * @since API 2.8.0
 */
public record ProfileFacts(
        String id,
        int order,
        BiFunction<PlayerId, PlayerId, List<HubElement>> content,
        BiFunction<HubClick, PlayerId, HubReply> onClick) {

    /** Checks the values. */
    public ProfileFacts {
        id = SettingId.of(id).toString();
        Guard.notNull(content, "content");
        Guard.notNull(onClick, "onClick");
    }

    /**
     * Makes facts whose buttons do nothing.
     *
     * @param id the id, {@code modId:key}
     * @param content what to show; gets the player who looks and then the player shown
     * @return the facts
     */
    public static ProfileFacts of(String id, BiFunction<PlayerId, PlayerId, List<HubElement>> content) {
        return new ProfileFacts(id, 0, content, (click, shown) -> HubReply.none());
    }

    /**
     * The same facts at another place.
     *
     * @param changed lower comes first
     * @return the new facts
     */
    public ProfileFacts withOrder(int changed) {
        return new ProfileFacts(id, changed, content, onClick);
    }

    /**
     * The same facts with something to do when a player presses a button or changes a control.
     *
     * @param action what it does; gets the click and the player shown
     * @return the new facts
     */
    public ProfileFacts onClick(BiFunction<HubClick, PlayerId, HubReply> action) {
        return new ProfileFacts(id, order, content, action);
    }
}
