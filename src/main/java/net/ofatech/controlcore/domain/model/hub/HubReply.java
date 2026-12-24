package net.ofatech.controlcore.domain.model.hub;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * What happens after a click. The page is always drawn again.
 *
 * @param notice a line for the player; empty text shows nothing
 * @param openPage the page to open next; empty stays on this one
 * @since API 2.8.0
 */
public record HubReply(Text notice, Optional<String> openPage) {

    /** Checks the values. */
    public HubReply {
        Guard.notNull(notice, "notice");
        Guard.notNull(openPage, "openPage");
    }

    /**
     * Stays on the page and says nothing.
     *
     * @return the reply
     */
    public static HubReply none() {
        return of(Text.of(""));
    }

    /**
     * Stays on the page and tells the player something.
     *
     * @param notice the line
     * @return the reply
     */
    public static HubReply of(Text notice) {
        return new HubReply(notice, Optional.empty());
    }

    /**
     * The same reply, opening another page.
     *
     * @param pageId the page's id
     * @return the new reply
     */
    public HubReply opening(String pageId) {
        return new HubReply(notice, Optional.of(pageId));
    }
}
