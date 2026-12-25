package net.ofatech.controlcore.domain.ports.config;

import net.ofatech.controlcore.domain.model.server.MaintenanceState;

public interface MaintenanceStore {

    MaintenanceState load();

    /** False when nothing can be saved, because the file could not be read. */
    boolean usable();

    boolean save(MaintenanceState state);
}
