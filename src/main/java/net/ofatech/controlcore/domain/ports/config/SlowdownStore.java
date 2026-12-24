package net.ofatech.controlcore.domain.ports.config;

import net.ofatech.controlcore.domain.model.server.SlowdownState;

public interface SlowdownStore {

    SlowdownState load();

    boolean save(SlowdownState state);
}
