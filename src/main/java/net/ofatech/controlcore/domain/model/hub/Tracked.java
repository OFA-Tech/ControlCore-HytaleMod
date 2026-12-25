package net.ofatech.controlcore.domain.model.hub;

import java.time.Instant;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * The one goal a player keeps in sight, drawn by ControlCore as a small box on the screen.
 *
 * @param id the id with the mod in front, for example {@code vampires:hunt}; kept in lower case
 * @param title the first line, cut after 60 characters
 * @param line what to do, cut after 100 characters
 * @param progress a bar with "done / total"; empty shows none
 * @param until what the box counts down to; empty shows no countdown
 * @since API 2.13.0
 */
public record Tracked(String id, Text title, Text line, Optional<Progress> progress, Optional<Instant> until) {

    /**
     * How far a goal is.
     *
     * @param done from 0 to {@code total}
     * @param total more than 0
     */
    public record Progress(int done, int total) {

        /** Checks the values. */
        public Progress {
            if (total <= 0 || done < 0 || done > total) {
                throw new DomainException("progress must be from 0 to a total above 0, not " + done + " of " + total);
            }
        }
    }

    /** Checks the values. */
    public Tracked {
        id = SettingId.of(id).toString();
        Guard.notNull(title, "title");
        Guard.notNull(line, "line");
        Guard.notNull(progress, "progress");
        Guard.notNull(until, "until");
    }

    /**
     * Makes a box without a bar or a countdown.
     *
     * @param id the id, {@code modId:key}
     * @param title the first line
     * @param line what to do
     * @return the box
     */
    public static Tracked of(String id, Text title, Text line) {
        return new Tracked(id, title, line, Optional.empty(), Optional.empty());
    }

    /**
     * The same box with a bar.
     *
     * @param done from 0 to {@code total}
     * @param total more than 0
     * @return the new box
     */
    public Tracked withProgress(int done, int total) {
        return new Tracked(id, title, line, Optional.of(new Progress(done, total)), until);
    }

    /**
     * The same box counting down to a moment. It stays at zero until it is replaced or ended.
     *
     * @param end the moment
     * @return the new box
     */
    public Tracked until(Instant end) {
        return new Tracked(id, title, line, progress, Optional.of(end));
    }
}
