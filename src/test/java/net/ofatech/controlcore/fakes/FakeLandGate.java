package net.ofatech.controlcore.fakes;

import net.ofatech.controlcore.domain.ports.game.LandGate;

public final class FakeLandGate implements LandGate {

    public volatile Rules rules;

    @Override
    public void listen(Rules rules) {
        this.rules = rules;
    }
}
