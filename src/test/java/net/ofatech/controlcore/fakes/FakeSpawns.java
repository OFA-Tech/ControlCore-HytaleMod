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
    public CompletableFuture<Boolean> go(PlayerId player, String world) {
        if (goFails || !spawns.containsKey(world)) {
            return CompletableFuture.completedFuture(false);
        }
        moved.add(player + "->" + world);
        return CompletableFuture.completedFuture(true);
    }

    @Override
    public CompletableFuture<Optional<Changed>> setAt(PlayerId player) {
        double[] at = standing.get(player);
        String world = inWorld.get(player);
        if (at == null || world == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        Spawn before = spawns.get(world);
        Spawn after = new Spawn(world, 1, at[0], at[1], at[2]);
        spawns.put(world, after);
        markedChanged.add(world);
        return CompletableFuture.completedFuture(Optional.of(new Changed(before, after)));
    }

    @Override
    public CompletableFuture<Optional<Changed>> reset(String world) {
        Spawn before = spawns.get(world);
        if (before == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        Spawn after = defaults.getOrDefault(world, new Spawn(world, 1, Double.NaN, Double.NaN, Double.NaN));
        spawns.put(world, after);
        markedChanged.add(world);
        return CompletableFuture.completedFuture(Optional.of(new Changed(before, after)));
    }
}
