package net.ofatech.controlcore.domain.model.hub;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * What a player did on a hub page.
 *
 * @param player the player
 * @param pageId the page
 * @param elementId the button, or the switch, slider, dropdown or field that changed
 * @param value the new value; empty for a button
 * @since API 2.8.0
 */
public record HubClick(PlayerId player, String pageId, String elementId, Optional<String> value) {

    /** Checks the values. */
    public HubClick {
        Guard.notNull(player, "player");
        Guard.notBlank(pageId, "pageId");
        Guard.notBlank(elementId, "elementId");
        Guard.notNull(value, "value");
    }

    /**
     * Makes the click of a button, for example to test a page.
     *
     * @param player the player
     * @param pageId the page
     * @param elementId the button
     * @return the click
     */
    public static HubClick of(PlayerId player, String pageId, String elementId) {
        return new HubClick(player, pageId, elementId, Optional.empty());
    }

    /**
     * The same click with a new value.
     *
     * @param changed the value
     * @return the new click
     */
    public HubClick withValue(String changed) {
        return new HubClick(player, pageId, elementId, Optional.of(changed));
    }
}
