package net.ofatech.controlcore.domain.model.hub;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * What happens after a click. The page is always drawn again.
 *
 * @param notice a line for the player; empty text shows nothing
 * @param openPage the page to open next; empty stays on this one
 * @param refused the click was not carried out, so what the player typed stays in its field; since API 2.26.0
 * @since API 2.8.0
 */
public record HubReply(Text notice, Optional<String> openPage, boolean refused) {

    /** Checks the values. */
    public HubReply {
        Guard.notNull(notice, "notice");
        Guard.notNull(openPage, "openPage");
    }

    /**
     * A reply that was not refused.
     *
     * @param notice a line for the player; empty text shows nothing
     * @param openPage the page to open next; empty stays on this one
     */
    public HubReply(Text notice, Optional<String> openPage) {
        this(notice, openPage, false);
    }

    /**
     * Stays on the page, says why the click was not carried out and keeps what the player typed.
     *
     * @param notice the line
     * @return the reply
     * @since API 2.26.0
     */
    public static HubReply refused(Text notice) {
        return new HubReply(notice, Optional.empty(), true);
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
        return new HubReply(notice, Optional.of(pageId), refused);
    }
}
