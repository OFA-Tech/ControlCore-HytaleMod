package net.ofatech.controlcore.fakes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.Spawns;

public final class FakeSpawns implements Spawns {

    public volatile boolean available = true;
    /** The spawn each world has now. */
    public final Map<String, Spawn> spawns = new ConcurrentHashMap<>();
    /** What a reset gives each world; a world not here has a default that is not worked out yet. */
    public final Map<String, Spawn> defaults = new ConcurrentHashMap<>();
    /** Where each player stands, and in which world. */
    public final Map<PlayerId, double[]> standing = new ConcurrentHashMap<>();

    public final Map<PlayerId, String> inWorld = new ConcurrentHashMap<>();
    public final List<String> moved = new ArrayList<>();
    /** One entry for each time the world's config was told it changed, as Hytale's save depends on it. */
    public final List<String> markedChanged = new ArrayList<>();

    public volatile boolean goFails;

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public List<String> worlds() {
        return new ArrayList<>(spawns.keySet());
    }

    @Override
    public Optional<Spawn> read(String world) {
        return Optional.ofNullable(spawns.get(world));
    }

    @Override
    public CompletableFuture<Boolean> go(PlayerId player, String world, java.util.function.BooleanSupplier claim) {
        if (goFails || !spawns.containsKey(world)) {
            return CompletableFuture.completedFuture(false);
        }
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        Runnable move = () -> {
            if (!claim.getAsBoolean()) {
                done.complete(false);
                return;
            }
            moved.add(player + "->" + world);
            done.complete(true);
        };
        if (holdMoves) {
            late.add(move);
        } else {
            move.run();
        }
        return done;
    }

    /** The world takes the move and runs it only when the test runs {@link #late}. */
    public volatile boolean holdMoves;

    public final List<Runnable> late = new java.util.concurrent.CopyOnWriteArrayList<>();

    @Override
    public CompletableFuture<Optional<Changed>> setAt(PlayerId player) {
        double[] at = standing.get(player);
        String world = inWorld.get(player);
        if (at == null || world == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        Spawn before = spawns.get(world);
        String beforeProvider = providers.getOrDefault(world, "");
        Spawn after = new Spawn(world, 1, at[0], at[1], at[2]);
        spawns.put(world, after);
        String afterProvider = "G:" + at[0] + "," + at[1] + "," + at[2];
        providers.put(world, afterProvider);
        markedChanged.add(world);
        return CompletableFuture.completedFuture(
                Optional.of(new Changed(before, after, beforeProvider, afterProvider)));
    }

    @Override
    public CompletableFuture<Optional<Changed>> reset(String world) {
        Spawn before = spawns.get(world);
        if (before == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        String beforeProvider = providers.getOrDefault(world, "");
        Spawn after = defaults.getOrDefault(world, new Spawn(world, 1, Double.NaN, Double.NaN, Double.NaN));
        spawns.put(world, after);
        providers.remove(world);
        markedChanged.add(world);
        return CompletableFuture.completedFuture(Optional.of(new Changed(before, after, beforeProvider, "")));
    }

    /** The provider text each world's config itself holds; a world not here holds none and uses its default. */
    public final Map<String, String> providers = new ConcurrentHashMap<>();
    /** What each restore was asked to put back, as the provider text, empty for the default. */
    public final List<String> restored = new ArrayList<>();
    /** Runs on the world's turn, just before a restore looks at the config: somebody else's change in the gap. */
    public volatile Runnable beforeRestore = () -> {};
    /** The old provider cannot be read back, as when a mod that made it is gone. */
    public volatile boolean unreadable;
    /** Hytale fails while the provider is put in. */
    public volatile boolean restoreFails;

    /** While set, a restore is not done until the test runs the work in {@link #held}: a world that answers late. */
    public volatile boolean hold;

    public final List<Runnable> held = new java.util.concurrent.CopyOnWriteArrayList<>();

    @Override
    public CompletableFuture<Restored> restore(String world, String expectedNow, String old) {
        if (!hold) {
            return CompletableFuture.completedFuture(restoreNow(world, expectedNow, old));
        }
        CompletableFuture<Restored> later = new CompletableFuture<>();
        held.add(() -> later.complete(restoreNow(world, expectedNow, old)));
        return later;
    }

    private Restored restoreNow(String world, String expectedNow, String old) {
        beforeRestore.run();
        if (!spawns.containsKey(world)) {
            return Restored.WORLD_GONE;
        }
        if (!providers.getOrDefault(world, "").equals(expectedNow)) {
            return Restored.CHANGED;
        }
        if (unreadable && !old.isEmpty() || restoreFails) {
            return Restored.FAILED;
        }
        restored.add(old);
        if (old.isEmpty()) {
            providers.remove(world);
            spawns.put(world, defaults.getOrDefault(world, new Spawn(world, 1, Double.NaN, Double.NaN, Double.NaN)));
        } else {
            providers.put(world, old);
            String[] at = old.startsWith("G:") ? old.substring(2).split(",") : new String[] {"0", "0", "0"};
            int points = old.startsWith("G:") ? 1 : 3;
            spawns.put(
                    world,
                    new Spawn(
                            world,
                            points,
                            Double.parseDouble(at[0]),
                            Double.parseDouble(at[1]),
                            Double.parseDouble(at[2])));
        }
        markedChanged.add(world);
        return Restored.DONE;
    }
}
