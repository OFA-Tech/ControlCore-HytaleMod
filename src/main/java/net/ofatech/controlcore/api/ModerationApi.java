package net.ofatech.controlcore.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Staff notes about players, and erasing what ControlCore keeps about a player for moderation. Reached with {@link
 * ControlCoreApi#moderation()}.
 *
 * <p>Without {@link #actingFor} the caller is the console and may do everything. With it, the same rights as on the
 * screen and the commands apply: a note needs the {@code ofatech.controlcore.players.notes} right (or an admin), and
 * {@link #forget} needs an admin. A refused call is a failed {@link Result} with the code {@code Moderation.Forbidden},
 * never an exception.
 *
 * @since API 2.20.0
 */
public interface ModerationApi {

    /** A note that staff wrote about a player. The player never sees it. {@code staff} is empty for the console. */
    record Note(String id, Instant at, PlayerId player, Optional<PlayerId> staff, String text) {}

    /** The same calls as {@code staff}: refused when they may not. */
    ModerationApi actingFor(PlayerId staff);

    /**
     * Writes a note of 1 to 500 characters. {@code Moderation.BadText} for another length, {@code Moderation.NotSaved}
     * when the file could not be written (the note is then not kept).
     */
    Result<Note> note(PlayerId player, String text);

    /** The notes about a player, oldest first. */
    Result<List<Note>> notes(PlayerId player);

    /**
     * Deletes everything moderation keeps about the player (admins only) and writes one History line with no content.
     *
     * @return how many records were deleted
     */
    Result<Integer> forget(PlayerId player);
}
