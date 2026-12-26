package net.ofatech.controlcore.application.worlds;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.ofatech.controlcore.api.PlayerMovementApi.Multiplier;
import net.ofatech.controlcore.api.PlayerMovementApi.Stat;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.ports.system.Log;

/**
 * The factors mods put on the speed and jump of players. Memory only: a mod adds them again when a player joins.
 * A mod that is not running at two checks in a row loses all of them.
 */
public final class MovementFactors {

    static final int MOST_PER_PLAYER_AND_STAT = 16;
    static final int NAME_LENGTH = 40;

    private record Key(String modId, String name, Stat stat) {}

    /** A stored factor and the number of the call that put it, so an old handle cannot remove a newer factor. */
    private record Entry(double factor, long serial) {}

    private final ModCatalog catalog;
    private final Log log;
    private final Map<PlayerId, Map<Key, Entry>> factors = new HashMap<>();
    private final Map<String, Integer> missing = new HashMap<>();
    private long serials;

    public MovementFactors(ModCatalog catalog, Log log) {
        this.catalog = catalog;
        this.log = log;
    }

    public boolean running(String modId) {
        return catalog.runningId(modId).isPresent();
    }

    /** Adds or replaces; the number of this call, or 0 if this would be the 17th of one player and stat. */
    synchronized long put(String modId, String name, PlayerId player, Stat stat, double factor) {
        Map<Key, Entry> own = factors.computeIfAbsent(player, id -> new LinkedHashMap<>());
        Key key = new Key(modId, name, stat);
        if (!own.containsKey(key)
                && own.keySet().stream().filter(k -> k.stat() == stat).count() >= MOST_PER_PLAYER_AND_STAT) {
            return 0;
        }
        own.put(key, new Entry(factor, ++serials));
        return serials;
    }

    /** Removes the factor only if it is still the one the call with this number put. */
    synchronized boolean removeIfStill(String modId, String name, PlayerId player, Stat stat, long serial) {
        Map<Key, Entry> own = factors.get(player);
        Key key = new Key(modId, name, stat);
        if (own == null || own.get(key) == null || own.get(key).serial() != serial) {
            return false;
        }
        return remove(modId, name, player, stat);
    }

    synchronized boolean remove(String modId, String name, PlayerId player, Stat stat) {
        Map<Key, Entry> own = factors.get(player);
        boolean removed = own != null && own.remove(new Key(modId, name, stat)) != null;
        if (own != null && own.isEmpty()) {
            factors.remove(player);
        }
        return removed;
    }

    synchronized int removeAll(String modId, PlayerId player) {
        Map<Key, Entry> own = factors.get(player);
        if (own == null) {
            return 0;
        }
        int before = own.size();
        own.keySet().removeIf(key -> key.modId().equals(modId));
        if (own.isEmpty()) {
            factors.remove(player);
        }
        return before - own.size();
    }

    synchronized void forget(PlayerId player) {
        factors.remove(player);
    }

    synchronized List<Multiplier> list(PlayerId player) {
        List<Multiplier> all = new ArrayList<>();
        factors.getOrDefault(player, Map.of())
                .forEach((key, factor) ->
                        all.add(new Multiplier(key.modId(), key.name(), player, key.stat(), factor.factor())));
        return List.copyOf(all);
    }

    synchronized List<Multiplier> list(PlayerId player, Stat stat) {
        return list(player).stream().filter(m -> m.stat() == stat).toList();
    }

    synchronized boolean any(PlayerId player) {
        return factors.containsKey(player);
    }

    synchronized Set<PlayerId> players() {
        return new HashSet<>(factors.keySet());
    }

    /** One look at the mods that hold factors; the players whose factors were dropped. */
    synchronized Set<PlayerId> dropMissingMods() {
        Set<String> holding = new LinkedHashSet<>();
        factors.values().forEach(own -> own.keySet().forEach(key -> holding.add(key.modId())));
        missing.keySet().retainAll(holding);
        Set<PlayerId> changed = new LinkedHashSet<>();
        for (String modId : holding) {
            if (running(modId)) {
                missing.remove(modId);
            } else if (missing.merge(modId, 1, Integer::sum) >= 2) {
                missing.remove(modId);
                int count = 0;
                Set<PlayerId> players = new LinkedHashSet<>();
                for (PlayerId player : List.copyOf(factors.keySet())) {
                    int gone = removeAll(modId, player);
                    if (gone > 0) {
                        count += gone;
                        players.add(player);
                    }
                }
                changed.addAll(players);
                log.warn("The mod " + modId + " is no longer running, so its " + count + " speed and jump factors on "
                        + players.size() + " players were removed");
            }
        }
        return changed;
    }
}
