package net.ofatech.controlcore.domain.model.guide;

import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.settings.SettingId;

/** The form of the ids and unlock keys of the Guide: {@code modId:key}, lower case, at most 64 characters. */
public final class GuideIds {

    /** The longest id or unlock key. */
    public static final int MAX_LENGTH = 64;

    private GuideIds() {}

    /**
     * Checks and folds an id or unlock key.
     *
     * @param text {@code modId:key}; upper case is folded to lower case
     * @param name what it is, for the message
     * @return the id in its normal form
     * @throws DomainException if it is not {@code modId:key} or is longer than 64 characters
     */
    public static String of(String text, String name) {
        String id = SettingId.of(text).toString();
        if (id.length() > MAX_LENGTH) {
            throw new DomainException("The " + name + " " + id + " is longer than " + MAX_LENGTH + " characters");
        }
        return id;
    }

    /**
     * The mod an id or key belongs to.
     *
     * @param id a checked id
     * @return the part before the colon
     */
    public static String mod(String id) {
        return id.substring(0, id.indexOf(':'));
    }
}
