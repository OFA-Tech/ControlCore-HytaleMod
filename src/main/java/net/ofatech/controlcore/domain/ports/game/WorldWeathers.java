package net.ofatech.controlcore.domain.ports.game;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** The forced weather of each world as Hytale keeps it (its weather resource and its config). Nothing is kept here. */
public interface WorldWeathers {

    /**
     * A world's weather.
     *
     * @param forced the weather forced now; empty while it changes by itself
     * @param saved the weather saved in the world's config; empty if none
     */
    record Sky(String world, String forced, String saved) {

        /** What History keeps: language-free, so the screen can translate it. */
        public String stored() {
            return forced + "|" + saved;
        }
    }

    /** What a change did. */
    record Changed(Sky before, Sky after) {}

    /** False when Hytale's Weather plugin, which owns {@code /weather}, is off. */
    boolean available();

    /** The names of the loaded worlds. */
    List<String> worlds();

    /** @return empty if there is no such world */
    Optional<Sky> read(String world);

    /** The weather ids {@code /weather set} takes, sorted, without Hytale's placeholder "Unknown". */
    List<String> types();

    /**
     * Forces a weather on the world's thread and saves it in the world's config, as {@code /weather set} does.
     *
     * @param weather an id from {@link #types}
     * @return empty if there is no such world or it did not answer
     */
    CompletableFuture<Optional<Changed>> set(String world, String weather);

    /** Lets the weather change by itself and clears the saved one, as {@code /weather reset} does, on the world's thread. */
    CompletableFuture<Optional<Changed>> clear(String world);

    /** What a restore did. */
    enum Restored {
        DONE,
        /** The world's forced or saved weather is not what was expected; nothing was changed. */
        CHANGED,
        WORLD_GONE,
        FAILED
    }

    /**
     * Puts a world's forced weather and its saved weather back, each as it was, on the world's thread, and only if
     * both are still exactly {@code expectedNow}; otherwise nothing is touched. The weather ids must be ones from
     * {@link #types}, or empty for none.
     */
    CompletableFuture<Restored> restore(String world, Sky expectedNow, Sky old);
}
