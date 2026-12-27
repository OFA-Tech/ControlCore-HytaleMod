package net.ofatech.controlcore.fakes;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.health.LagSpike;
import net.ofatech.controlcore.domain.ports.system.LagSpikeStore;

public final class FakeLagSpikeStore implements LagSpikeStore {

    public List<LagSpike> saved = List.of();

    @Override
    public Optional<List<LagSpike>> load() {
        return Optional.of(saved);
    }

    @Override
    public boolean save(List<LagSpike> spikes) {
        saved = List.copyOf(spikes);
        return true;
    }

    @Override
    public boolean newer() {
        return false;
    }
}
