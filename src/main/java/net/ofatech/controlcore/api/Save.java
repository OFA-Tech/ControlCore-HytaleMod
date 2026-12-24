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
     * @param json the whole new content, as JSON
     * @return a failure with the code {@code Saves.Protected} if the save must not be written over, so tell the player
     *     that nothing is being kept
     */
    Result<Void> write(String json);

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
