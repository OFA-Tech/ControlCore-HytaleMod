package net.ofatech.controlcore.api;

import net.ofatech.controlcore.domain.model.text.Text;

/**
 * How a link is doing.
 *
 * @param link the link
 * @param state its state
 * @param reason why it is off, for admins; empty when it is on
 * @since API 2.7.0
 */
public record LinkStatus(Link link, State state, Text reason) {

    /** A link's state. */
    public enum State {
        /** The server has not finished starting. */
        WAITING,
        /** It works. */
        ON,
        /** An admin switched it off. */
        OFF_BY_ADMIN,
        /** A mod it needs is not installed or not running. */
        MISSING_MOD,
        /** A mod it needs has a version that does not fit. */
        WRONG_VERSION,
        /** It could not start, or one part of it failed five times in a row. */
        FAILED
    }
}
