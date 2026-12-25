package net.ofatech.controlcore.domain.ports.game;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** The game time of each world as Hytale keeps it (its world time and its config). Nothing is kept here. */
public interface WorldTimes {

    /** The named times of day of Hytale's {@code /time}. */
    enum Period {
        DAWN,
        MIDDAY,
        DUSK,
        MIDNIGHT
    }

    /**
     * A world's time.
     *
     * @param minuteOfDay 0 to 1439, the time of day on the 24-hour clock
     * @param day the day of the game year Hytale's {@code /time} shows
     */
    record Clock(String world, int minuteOfDay, int day, boolean paused) {

        /** The time of day, as {@code 14:30}. */
        public String at() {
            return "%02d:%02d".formatted(minuteOfDay / 60, minuteOfDay % 60);
        }

        /** What History keeps: language-free, so the screen can translate it. */
        public String stored() {
            return at() + "|" + day + "|" + (paused ? "paused" : "");
        }
    }

    /** What a change did. */
    record Changed(Clock before, Clock after) {}

    /** The names of the loaded worlds. */
    List<String> worlds();

    /** @return empty if there is no such world */
    Optional<Clock> read(String world);

    /**
     * Sets the time of day, as {@code /time <hour>} does, on the world's thread. Hytale only moves time forward, so an
     * earlier time of the day means that time tomorrow.
     *
     * @param hour 0 to 24
     * @return empty if there is no such world or it did not answer
     */
    CompletableFuture<Optional<Changed>> setHour(String world, double hour);

    /** As {@link #setHour}, for one of Hytale's named times of day. */
    CompletableFuture<Optional<Changed>> setPeriod(String world, Period period);

    /**
     * Pauses or resumes the world's time on its thread and tells Hytale the config changed, as {@code /time pause}
     * does. {@code /time pause} flips; this sets.
     *
     * @return empty if there is no such world or it did not answer
     */
    CompletableFuture<Optional<Changed>> setPaused(String world, boolean paused);
}
