package net.ofatech.controlcore.api;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The game time of Hytale's worlds ({@code /time <hour>}, {@code /time Dawn} and the other named times, {@code /time
 * pause}). Hytale keeps it in the world; ControlCore keeps nothing. Changes are recorded in History (kind {@code TIME})
 * with who made them, before and after, and cannot be undone. Changes that Hytale's commands or other mods make are not
 * recorded, because Hytale has no event for them.
 *
 * <p>Hytale writes a changed time into the world's config only when the world stops, as it does for {@code /time}, so
 * a crash loses it. A pause is written with the next periodic save.
 *
 * <p>With {@link #actingFor}, a player needs the permission of the matching Hytale command: {@code time <hour>},
 * {@code time Dawn}, {@code time Midday}, {@code time Dusk}, {@code time Midnight} or {@code time pause}; one that
 * cannot be found or resolved refuses. While a mod has declared with {@link WorldApi#keepsTime} that it keeps a world's
 * time, every call here that changes that world's time or pause is refused with {@code Time.Kept}, whoever calls.
 * Changes may be called from any thread.
 *
 * @since API 2.14.0
 */
public interface TimeApi {

    /** The named times of day of Hytale's {@code /time}, which Hytale works out from the length of its day. */
    enum Period {
        DAWN,
        MIDDAY,
        DUSK,
        MIDNIGHT
    }

    /**
     * The time of one world.
     *
     * @param hour 0 to 23
     * @param minute 0 to 59
     * @param day the day of the game year, as Hytale's {@code /time} shows it
     * @param paused whether the world's time stands still
     * @param keptBy the running mods that said, with {@link WorldApi#keepsTime}, that they keep this world's time, each
     *     as {@code name (id)}; while there is one, calls here that change this world's time or pause are refused
     */
    record Time(String world, int hour, int minute, int day, boolean paused, List<String> keptBy) {

        /** Copies the list. */
        public Time {
            keptBy = List.copyOf(keptBy);
        }
    }

    /** The same, limited to what {@code player} may do as themselves. */
    TimeApi actingFor(PlayerId player);

    /**
     * The time of each loaded world. With {@link #actingFor} it is empty for a player who may use none of Hytale's time
     * commands.
     */
    List<Time> list();

    /**
     * Sets the time of day. Hytale only moves time forward, so an earlier time of the day means that time tomorrow.
     *
     * @param world the world's name
     * @param hour 0 to 24, with a fraction for minutes
     * @return the name of the world, or why not: {@code Time.BadHour}, {@code Time.Kept}, {@code Time.UnknownWorld},
     *     {@code Time.Forbidden}, {@code Time.PermissionUnknown}
     */
    CompletableFuture<Result<String>> set(String world, double hour);

    /** Sets the time of day to one of Hytale's named times, as the same {@code /time} subcommand does. */
    CompletableFuture<Result<String>> set(String world, Period period);

    /**
     * Pauses or resumes the world's time. Setting what it already is changes and records nothing. Needs the permission
     * of Hytale's {@code time pause}, which flips the state; this sets it.
     */
    CompletableFuture<Result<String>> setPaused(String world, boolean paused);
}
