package net.ofatech.controlcore.domain.ports.game;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.players.DeathRules.Outcome;

public interface DeathGate {

    interface Rules {
        Outcome outcome(PlayerId player, String world, boolean gameKeepsItems);
    }

    DeathGate NONE = rules -> {};

    void listen(Rules rules);
}
