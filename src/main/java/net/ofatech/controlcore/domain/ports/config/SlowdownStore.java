package net.ofatech.controlcore.domain.ports.config;

import net.ofatech.controlcore.domain.model.server.SlowdownState;

public interface SlowdownStore {

    SlowdownState load();

    /** False after the file could not be read; then nothing new is lowered. */
    boolean usable();

    boolean save(SlowdownState state);
}
