package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.OptionalInt;

/**
 * The version of the files whose top-level names are setting ids or permission targets. Those always hold a colon or
 * start with {@code setting:}, {@code category:} or {@code mod:}, so a name without one is free for the version.
 *
 * <p>The value is a number in a values file, which ControlCore 0.22.2 reads as text. It is an object in the permissions
 * file, which 0.22.2 reads as a rule with nothing in it; a number there would make it refuse the whole file.
 */
final class SettingFileFormat {

    static final String KEY = "saveVersion";

    /**
     * What a SaveFormat for these files says: version 1, and the step from 0 (a file with no version) changes nothing.
     * The persistence layer may not use the api package, so this is the number alone.
     */
    // shortcut: no step ever runs because 1 is the only version; add them here when it is raised
    static final int CURRENT = 1;

    private SettingFileFormat() {}

    static JsonElement marker(boolean asObject) {
        JsonPrimitive number = new JsonPrimitive(CURRENT);
        if (!asObject) {
            return number;
        }
        JsonObject object = new JsonObject();
        object.add("version", number);
        return object;
    }

    /** The version a marker holds, or empty when it does not hold a whole number of 1 or more. */
    static OptionalInt versionOf(JsonElement marker) {
        JsonElement number = marker != null
                        && marker.isJsonObject()
                        && marker.getAsJsonObject().size() == 1
                ? marker.getAsJsonObject().get("version")
                : marker;
        return number != null
                        && number.isJsonPrimitive()
                        && number.getAsJsonPrimitive().isNumber()
                ? whole(number.getAsString())
                : OptionalInt.empty();
    }

    /** The same, for a marker read as text, as the settings check reads it. */
    static OptionalInt versionOf(String number) {
        return whole(number);
    }

    private static OptionalInt whole(String text) {
        try {
            int version = new BigDecimal(text).intValueExact();
            return version >= 1 ? OptionalInt.of(version) : OptionalInt.empty();
        } catch (ArithmeticException | NumberFormatException e) {
            return OptionalInt.empty();
        }
    }
}
