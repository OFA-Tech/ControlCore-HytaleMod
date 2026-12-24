package net.ofatech.controlcore.domain.model.hub;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * A button on a hub page.
 *
 * @param id the button's id, used once per page
 * @param label the text on it
 * @param unavailable why it cannot be used now; it is grey and shows this. Empty if it can be used
 * @param danger whether it destroys something and needs a second press
 * @since API 2.8.0
 */
public record HubButton(String id, Text label, Optional<Text> unavailable, boolean danger) {

    /** Checks the values. */
    public HubButton {
        Guard.notBlank(id, "id");
        Guard.notNull(label, "label");
        Guard.notNull(unavailable, "unavailable");
    }

    /**
     * Makes a button that can be used.
     *
     * @param id the button's id
     * @param label the text on it
     * @return the button
     */
    public static HubButton of(String id, Text label) {
        return new HubButton(id, label, Optional.empty(), false);
    }

    /**
     * The same button, grey, with the reason.
     *
     * @param reason why it cannot be used now
     * @return the new button
     */
    public HubButton unavailable(Text reason) {
        return new HubButton(id, label, Optional.of(reason), danger);
    }

    /**
     * The same button, needing a second press.
     *
     * @return the new button
     */
    public HubButton dangerous() {
        return new HubButton(id, label, unavailable, true);
    }
}
