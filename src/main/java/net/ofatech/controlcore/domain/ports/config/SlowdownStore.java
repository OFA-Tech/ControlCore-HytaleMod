package net.ofatech.controlcore.domain.ports.config;

import net.ofatech.controlcore.domain.model.server.SlowdownState;

public interface SlowdownStore {

    SlowdownState load();

    boolean save(SlowdownState state);

    /** False after the file could not be read or moved aside; then nothing new is lowered. */
    boolean usable();
}
