package net.ofatech.controlcore.domain.model.hub;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.keys.KeyAction;

/**
 * A button on Home that runs a command as the admin who presses it.
 *
 * @param name the text on the button, used once whatever its case
 * @param command the command it runs; a {@code /} in front and quotes around it are taken off
 * @param confirm whether it needs a second press
 * @since API 2.8.0
 */
public record Shortcut(String name, String command, boolean confirm) {

    /** Checks the values. */
    public Shortcut {
        name = Guard.notBlank(name, "name").strip();
        command = Guard.notBlank(KeyAction.normalizeCommand(Guard.notNull(command, "command")), "command");
    }

    /**
     * Makes a shortcut that runs at the first press.
     *
     * @param name the text on the button
     * @param command the command it runs
     * @return the shortcut
     */
    public static Shortcut of(String name, String command) {
        return new Shortcut(name, command, false);
    }

    /**
     * The same shortcut, needing a second press.
     *
     * @return the new shortcut
     */
    public Shortcut withConfirm() {
        return new Shortcut(name, command, true);
    }
}
