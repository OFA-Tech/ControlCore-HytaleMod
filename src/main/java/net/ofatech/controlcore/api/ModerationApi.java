package net.ofatech.controlcore.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Staff notes about players, and erasing what ControlCore keeps about a player for moderation. Reached with {@link
 * ControlCoreApi#moderation()}.
 *
 * <p>For notes and forget, without {@link #actingFor} the caller is the console. With it, the same rights as on the
 * screen and the commands apply: a note needs the {@code ofatech.controlcore.players.notes} right (or an admin), and
 * {@link #forget} needs an admin. A refused call is a failed {@link Result} with the code {@code Moderation.Forbidden},
 * never an exception.
 *
 * @since API 2.20.0
 */
public interface ModerationApi {

    /** A note that staff wrote about a player. The player never sees it. {@code staff} is empty for the console. */
    record Note(String id, Instant at, PlayerId player, Optional<PlayerId> staff, String text) {}

    /** @since API 2.21.0 */
    enum StepStatus {
        NONE,
        PENDING,
        RAN,
        FAILED,
        /** A mute step that changed nothing: a mute ending no sooner was already running. */
        KEPT
    }

    /** A warning; {@code staff} is hidden from the warned player. {@code step} is the configured action and length. */
    record Warning(
            String id,
            Instant at,
            PlayerId player,
            Optional<PlayerId> staff,
            String reason,
            Optional<String> step,
            StepStatus stepStatus) {}

    /** A saved warning and the player's count within the last 30 days. @since API 2.21.0 */
    record WarningReceipt(Warning warning, int count) {}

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

    /**
     * Saves a warning, then tries any configured step. Requires {@link #actingFor} and Warn. A failed step is
     * reported on the saved warning; a failed save returns no receipt and never starts the step.
     *
     * @since API 2.21.0
     */
    default Result<WarningReceipt> warn(PlayerId player, String reason) {
        return Result.failure(Error.failure("Moderation.Unavailable", "Warnings are not available."));
    }

    /** Requires {@link #actingFor}; players may see their own warnings, and Warn allows seeing other players'. */
    default Result<List<Warning>> warnings(PlayerId player) {
        return Result.failure(Error.failure("Moderation.Unavailable", "Warnings are not available."));
    }

    /** Requires {@link #actingFor} and Warn. Does not undo any step. @since API 2.21.0 */
    default Result<Boolean> deleteWarning(PlayerId player, String id) {
        return Result.failure(Error.failure("Moderation.Unavailable", "Warnings are not available."));
    }
}
