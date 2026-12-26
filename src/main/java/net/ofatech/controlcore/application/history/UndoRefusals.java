package net.ofatech.controlcore.application.history;

import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;

/** The two reasons an undo of what Hytale keeps is refused for, shared by every kind that has them. */
public final class UndoRefusals {

    private UndoRefusals() {}

    /** The entry was written before History kept the whole old state, or what it holds is damaged. */
    public static Error notEnough() {
        return Error.conflict(
                "History.NoUndo",
                Text.key(
                        "controlcore.errors.history.no_undo",
                        "This entry does not hold enough to undo it: it was recorded before ControlCore kept the whole old state."));
    }

    /** The thread waiting for the undo was interrupted; whether the undo ran is in History. */
    public static Error interrupted() {
        return Error.failure(
                "History.UndoInterrupted",
                Text.key(
                        "controlcore.errors.history.undo_interrupted",
                        "The wait for the undo was interrupted. Look in History to see whether it was done."));
    }

    /** What the entry changed is not what is there now. */
    public static Error changedAgain() {
        return Error.conflict(
                "History.Changed",
                Text.key(
                        "controlcore.errors.history.changed",
                        "This was changed again since. Roll the newer change back first."));
    }
}
