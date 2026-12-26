package net.ofatech.controlcore.fakes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.Warps;

public final class FakeWarps implements Warps {

    public volatile boolean available = true;
    public final Map<String, Warp> warps = new ConcurrentHashMap<>();
    /** The worlds that are loaded. */
    public final java.util.Set<String> worlds = ConcurrentHashMap.newKeySet();

    public FakeWarps() {
        worlds.add("default");
    }
    /** Where each player stands. */
    public final Map<PlayerId, double[]> standing = new ConcurrentHashMap<>();
    /** Warps another mod protects, by id, with its reason. */
    public final Map<String, Optional<String>> protectedBy = new ConcurrentHashMap<>();

    public final List<String> asked = new ArrayList<>();
    public final List<String> moved = new ArrayList<>();
    public volatile boolean goFails;
    /** Runs just before a warp is kept: somebody else's change in the gap. */
    public volatile Runnable beforeKeep = () -> {};

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public List<Warp> all() {
        return new ArrayList<>(warps.values());
    }

    @Override
    public Optional<Veto> veto(Warp warp, boolean remove) {
        asked.add((remove ? "remove:" : "replace:") + warp.id());
        return Optional.ofNullable(protectedBy.get(warp.id().toLowerCase(Locale.ROOT)))
                .map(Veto::new);
    }

    @Override
    public CompletableFuture<Optional<Placed>> placeAt(PlayerId player, String id, String creator) {
        double[] at = standing.get(player);
        if (at == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        Warp warp =
                new Warp(id, "default", at[0], at[1], at[2], 0.5f, 1.5f, Float.NaN, creator, "2026-12-25T10:00:00Z", 1);
        return CompletableFuture.completedFuture(Optional.of(new Placed() {
            @Override
            public Warp warp() {
                return warp;
            }

            @Override
            public Kept keep(boolean replace) {
                beforeKeep.run();
                String key = id.toLowerCase(Locale.ROOT);
                Warp old = warps.get(key);
                if (old != null && !replace) {
                    return new Kept(false, Optional.empty());
                }
                warps.put(key, warp);
                return new Kept(true, Optional.ofNullable(old));
            }
        }));
    }

    @Override
    public Optional<Warp> remove(String id) {
        return Optional.ofNullable(warps.remove(id.toLowerCase(Locale.ROOT)));
    }

    @Override
    public boolean hasWorld(String world) {
        return worlds.contains(world);
    }

    /** What the last restore was asked to put back, or take away. */
    public final List<String> restored = new ArrayList<>();

    /** Runs just before a restore looks at the warp: somebody else's change in the gap. */
    public volatile Runnable beforeRestore = () -> {};

    @Override
    public Restored restore(Optional<Warp> expectedNow, Optional<Warp> old) {
        beforeRestore.run();
        String id = expectedNow.or(() -> old).orElseThrow().id().toLowerCase(Locale.ROOT);
        Warp now = warps.get(id);
        boolean same = expectedNow.isEmpty() ? now == null : expectedNow.get().same(now);
        if (!same) {
            return Restored.CHANGED;
        }
        restored.add(old.map(Warp::stored).orElse("remove:" + id));
        if (old.isEmpty()) {
            warps.remove(id);
        } else {
            warps.put(id, old.get());
        }
        return Restored.DONE;
    }

    @Override
    public CompletableFuture<Boolean> go(PlayerId player, String id) {
        if (goFails || !warps.containsKey(id.toLowerCase(Locale.ROOT))) {
            return CompletableFuture.completedFuture(false);
        }
        moved.add(player + "->" + id.toLowerCase(Locale.ROOT));
        return CompletableFuture.completedFuture(true);
    }
}
