package net.ofatech.controlcore.api;

import java.util.Optional;

/**
 * Something in a settings file that ControlCore does not understand. Never holds a value from the file.
 *
 * @param file the file's name, for example {@code SettingValues.json}
 * @param line the line the entry starts on, 0 for a whole file
 * @param key what was written as the key, with the field after a space inside a permission rule; empty when the
 *     text does not look like a key
 * @param kind what is wrong
 * @param suggestion the key that was probably meant
 * @since API 2.12.0
 */
public record SettingsIssue(String file, int line, String key, Kind kind, Optional<String> suggestion) {

    /** @since API 2.12.0 */
    public enum Kind {
        /** A key, or a field of a permission rule, that does nothing. */
        UNKNOWN_KEY,
        /** A value, or a permission rule, that cannot be read. */
        WRONG_VALUE,
        /** A key written twice: the file is moved aside at the next start and none of it is used. */
        DUPLICATE_KEY,
        /** A whole file that cannot be read now, or could not be at start. */
        UNREADABLE_FILE
    }
}
