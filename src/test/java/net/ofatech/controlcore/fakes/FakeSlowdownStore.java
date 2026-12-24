package net.ofatech.controlcore.fakes;

import net.ofatech.controlcore.domain.model.server.SlowdownState;
import net.ofatech.controlcore.domain.ports.config.SlowdownStore;

public final class FakeSlowdownStore implements SlowdownStore {

    public SlowdownState state = SlowdownState.NONE;
    public boolean writable = true;

    @Override
    public SlowdownState load() {
        return state;
    }

    @Override
    public boolean save(SlowdownState next) {
        if (writable) {
            state = next;
        }
        return writable;
    }

    @Override
    public boolean usable() {
        return writable;
    }
}
