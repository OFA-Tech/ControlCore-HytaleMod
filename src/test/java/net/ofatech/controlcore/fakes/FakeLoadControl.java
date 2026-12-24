package net.ofatech.controlcore.fakes;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.ports.game.LoadControl;

public final class FakeLoadControl implements LoadControl {

    public int view = 12;
    public final Map<String, Boolean> spawning = new LinkedHashMap<>();

    @Override
    public int viewDistance() {
        return view;
    }

    @Override
    public void setViewDistance(int chunks) {
        view = chunks;
    }

    @Override
    public Optional<Boolean> spawning(String world) {
        return Optional.ofNullable(spawning.get(world));
    }

    @Override
    public void setSpawning(String world, boolean on) {
        spawning.replace(world, on);
    }
}
