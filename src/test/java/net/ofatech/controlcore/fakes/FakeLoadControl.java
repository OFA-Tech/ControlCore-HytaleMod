package net.ofatech.controlcore.fakes;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntConsumer;
import net.ofatech.controlcore.domain.ports.game.LoadControl;

public final class FakeLoadControl implements LoadControl {

    public int view = 12;
    /** Every view distance that was to be kept in config.json. */
    public final List<Integer> saved = new ArrayList<>();

    public final Set<String> gone = new HashSet<>();
    public boolean viewFails;
    public final Set<String> spawningFails = new HashSet<>();
    public Error spawningThrows;
    public IntConsumer onView = chunks -> {};
    public final Map<String, Boolean> spawning = new LinkedHashMap<>();

    @Override
    public int viewDistance() {
        return view;
    }

    @Override
    public void setViewDistance(int chunks, boolean save) {
        if (viewFails) {
            throw new IllegalStateException("no view distance");
        }
        view = chunks;
        if (save) {
            saved.add(chunks);
        }
        onView.accept(chunks);
    }

    @Override
    public boolean exists(String world) {
        return !gone.contains(world);
    }

    @Override
    public Optional<Boolean> spawning(String world) {
        return Optional.ofNullable(spawning.get(world));
    }

    @Override
    public void setSpawning(String world, boolean on) {
        if (spawningFails.contains(world)) {
            throw new IllegalStateException("no spawning in " + world);
        }
        if (spawningThrows != null) {
            throw spawningThrows;
        }
        spawning.replace(world, on);
    }
}
