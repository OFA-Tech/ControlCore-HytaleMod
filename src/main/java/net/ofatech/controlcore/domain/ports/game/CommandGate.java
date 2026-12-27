package net.ofatech.controlcore.domain.ports.game;

import net.ofatech.controlcore.domain.model.PlayerId;

/** Sees every command a player types, before the game runs it. */
public interface CommandGate {

    void listen(Rules rules);

    void observe(Observer observer);

    /** A key or shortcut passed the same check as a typed command; it has no packet to observe. */
    void controlled(PlayerId player, String command);

    interface Observer {
        boolean watching();

        /** Receives only the canonical path of a known, authorized command. */
        void ran(PlayerId player, String name, String path);
    }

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
