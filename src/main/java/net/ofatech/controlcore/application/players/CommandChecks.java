package net.ofatech.controlcore.application.players;

import net.ofatech.controlcore.domain.model.PlayerId;

/** Whether a mod has stopped a player from running a command. */
public interface CommandChecks {

    /**
     * Tells the player when it says no.
     *
     * @param command the text the game would run, without the leading slash
     */
    boolean mayRun(PlayerId player, String command);

    default boolean mayRunFromControl(PlayerId player, String command) {
        return mayRun(player, command);
    }
}
