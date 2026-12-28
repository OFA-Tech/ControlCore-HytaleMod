package net.ofatech.controlcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.result.Result;

/** One saved thing of a mod, a file or a player's value, kept with its version number. */
public interface Save {

    /**
     * Reads the save, upgrading it first if it is older.
     *
     * @return the JSON in the current version, or empty if there is none or it cannot be used; {@link #state()} says
     *     which
     */
    Optional<String> read();

    /**
     * Writes the save in the current version.
     *
     * <p>A file is on disk when this returns. A player save is only in memory then: it reaches the disk with all other
     * player data, at the latest 5 minutes later or when the server stops normally. A crash before that loses it, so
     * call {@link #flush()} after a change that must survive one.
     *
     * <p>A text refused with {@code Saves.NotJson} counts as not saved, as after {@link #notMade()} (API 2.27.0).
     *
     * @param json the whole new content, as JSON
     * @return a failure with the code {@code Saves.Protected} if the save must not be written over, so tell the player
     *     that nothing is being kept; {@code Saves.NotJson} if it is not JSON; or {@code Saves.Failed} if the file could
     *     not be written
     */
    Result<Void> write(String json);

    /**
     * Puts what was written on disk now, so that a crash of the server does not lose it. A power cut still can.
     *
     * <p>For a player save this writes the whole {@code players.json}, with every player's data. Use it for rare and
     * important moments, such as before a player travels to another world, never every tick. It may be called from any
     * thread, a world thread included, but that thread waits until the file is written. For a file, which
     * {@link #write} already puts on disk, it only tells whether the last write worked.
     *
     * @return success if everything written so far is on disk; a failure with the code {@code Saves.Protected} if the
     *     save must not be written over, or {@code Saves.Failed} if the disk refused. After a failure a player save stays
     *     in memory and is tried again later; a file must be written again
     */
    Result<Void> flush();

    /**
     * Says that there was something to write but your mod could not turn it into text, so {@link #write} is never
     * reached. Nothing is written and the old content stays. Until a later {@link #write} of this save works,
     * {@link #flush()} fails and admins see it on {@code /cc-saves}, the Health page and the diagnostics report.
     * Does nothing for a protected save, which they already see.
     *
     * @since API 2.27.0
     */
    default void notMade() {}

    /**
     * How the save was found. Reads it first if nothing was read yet.
     *
     * @return the state
     */
    State state();

    /** How a save was found. */
    enum State {
        /** Nothing is saved yet. */
        EMPTY,
        /** Saved in the current version. */
        CURRENT,
        /** Was older and has been upgraded; a copy of the old one was kept. */
        UPGRADED,
        /** Made by a newer version of the mod. Not read and never written over. */
        NEWER,
        /** Was damaged. It was kept under another name and the save starts empty. */
        DAMAGED,
        /** An upgrade failed. The old save is untouched and never written over. */
        UPGRADE_FAILED,
        /** Could not be opened. Untouched and not written over until a restart. */
        UNREADABLE
    }
}
