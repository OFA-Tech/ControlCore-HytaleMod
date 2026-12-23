package net.ofatech.controlcore.fakes;

import net.ofatech.controlcore.domain.ports.game.DeathGate;

public final class FakeDeathGate implements DeathGate {

    public volatile Rules rules;

    @Override
    public void listen(Rules rules) {
        this.rules = rules;
    }
}
