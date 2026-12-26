package net.ofatech.controlcore.fakes;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandGate;

public final class FakeCommandGate implements CommandGate {

    public volatile Rules rules;

    @Override
    public void listen(Rules rules) {
        this.rules = rules;
    }

    /** What the player types, with the leading slash; true when the game would still run it. */
    public boolean types(PlayerId player, String message) {
        return rules == null || !message.startsWith("/") || rules.mayRun(player, message.substring(1));
    }
}
