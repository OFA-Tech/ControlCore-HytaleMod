package net.ofatech.controlcore.fakes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.ports.game.WorldWeathers;

/** Forces a weather the way Hytale's {@code /weather set} does: the live weather and the saved one both change. */
public final class FakeWorldWeathers implements WorldWeathers {

    public final Map<String, Sky> skies = new ConcurrentHashMap<>();
    public final List<String> types = new ArrayList<>(List.of("Zone1_Sunny", "Zone1_Rain", "Zone3_Storm"));
    /** One entry for each time a world was changed, as {@code world:forced:saved}. */
    public final List<String> written = new ArrayList<>();

    public volatile boolean on = true;
    public volatile boolean fails;

    public void world(String name, String forced, String saved) {
        skies.put(name, new Sky(name, forced, saved));
    }

    @Override
    public boolean available() {
        return on;
    }

    @Override
    public List<String> worlds() {
        return new ArrayList<>(skies.keySet());
    }

    @Override
    public Optional<Sky> read(String world) {
        return Optional.ofNullable(skies.get(world));
    }

    @Override
    public List<String> types() {
        return List.copyOf(types);
    }

    @Override
    public CompletableFuture<Optional<Changed>> set(String world, String weather) {
        return change(world, weather);
    }

    @Override
    public CompletableFuture<Optional<Changed>> clear(String world) {
        return change(world, "");
    }

    /** One entry for each restore, as {@code world:forced:saved}. */
    public final List<String> restored = new ArrayList<>();
    /** Runs between the service's look and the swap, as another thread or a Hytale command could. */
    public volatile Runnable beforeRestore = () -> {};

    /** While set, a restore is not done until the test runs the work in {@link #held}: a world that answers late. */
    public volatile boolean hold;

    public final List<Runnable> held = new java.util.concurrent.CopyOnWriteArrayList<>();

    @Override
    public CompletableFuture<Restored> restore(String world, Sky expectedNow, Sky old) {
        if (!hold) {
            return restoreNow(world, expectedNow, old);
        }
        CompletableFuture<Restored> later = new CompletableFuture<>();
        held.add(() -> restoreNow(world, expectedNow, old).thenAccept(later::complete));
        return later;
    }

    private CompletableFuture<Restored> restoreNow(String world, Sky expectedNow, Sky old) {
        beforeRestore.run();
        Sky now = skies.get(world);
        if (now == null) {
            return CompletableFuture.completedFuture(Restored.WORLD_GONE);
        }
        if (fails) {
            return CompletableFuture.completedFuture(Restored.FAILED);
        }
        if (!now.forced().equals(expectedNow.forced()) || !now.saved().equals(expectedNow.saved())) {
            return CompletableFuture.completedFuture(Restored.CHANGED);
        }
        skies.put(world, new Sky(world, old.forced(), old.saved()));
        restored.add(world + ":" + old.forced() + ":" + old.saved());
        return CompletableFuture.completedFuture(Restored.DONE);
    }

    private CompletableFuture<Optional<Changed>> change(String world, String weather) {
        Sky before = skies.get(world);
        if (before == null || fails) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        Sky after = new Sky(world, weather, weather);
        skies.put(world, after);
        written.add(world + ":" + weather + ":" + weather);
        return CompletableFuture.completedFuture(Optional.of(new Changed(before, after)));
    }
}
