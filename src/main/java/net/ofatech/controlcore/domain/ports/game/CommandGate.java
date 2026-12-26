package net.ofatech.controlcore.domain.ports.game;

import net.ofatech.controlcore.domain.model.PlayerId;

/** Sees every command a player types, before the game runs it. */
public interface CommandGate {

    void listen(Rules rules);

    interface Rules {

        /**
         * Called on a network thread, with no lock held.
         *
         * @param command the text the game would run, without the leading slash
         * @return false to drop the command whole
         */
        boolean mayRun(PlayerId player, String command);
    }
}
