package net.ofatech.controlcore.domain.ports.config;

import java.util.Optional;

/** Puts a version number around a mod's saved text, and finds it again. */
public interface SaveText {

    String wrap(int version, String json);

    /** Empty when the text is damaged. Undamaged text without a version is version 0, returned as it was. */
    Optional<Found> read(String text);

    boolean isJson(String text);

    record Found(int version, String body, boolean json) {}
}
