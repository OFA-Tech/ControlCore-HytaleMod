package net.ofatech.controlcore.domain.ports.system;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.health.LagSpike;

/** Persists the lag-spike history. */
public interface LagSpikeStore {

    /** Reads the saved history, or empty when there is no file yet. */
    Optional<List<LagSpike>> load();

    /** Writes the history; false when the file could not be saved. */
    boolean save(List<LagSpike> spikes);

    /** True when the file was made by a newer version and is left untouched. */
    boolean newer();
}
