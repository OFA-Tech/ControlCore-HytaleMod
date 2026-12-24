package net.ofatech.controlcore.domain.ports.config;

import java.nio.file.Path;
import java.util.Map;

/** Where the admins' changes to materials are kept, and how they are written as JSON. */
public interface MaterialFile {

    /**
     * What admins changed.
     *
     * @param values the numbers, by material and then by kind of value
     * @param items the items machines make, by material and then by form
     */
    record Changes(Map<String, Map<String, Double>> values, Map<String, Map<String, String>> items) {

        public static final Changes NONE = new Changes(Map.of(), Map.of());
    }

    Path path();

    String write(Changes changes);

    /** Throws a {@link RuntimeException} if the text has an id or a number that cannot be used. */
    Changes read(String json);
}
