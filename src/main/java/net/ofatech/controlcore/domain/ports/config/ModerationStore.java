package net.ofatech.controlcore.domain.ports.config;

import net.ofatech.controlcore.domain.model.moderation.ModerationData;

public interface ModerationStore {

    ModerationData load();

    /** False after the file could not be read or is from a newer version; then nothing is written over it. */
    boolean usable();

    boolean save(ModerationData data);
}
