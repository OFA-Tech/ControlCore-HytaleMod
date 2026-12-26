package net.ofatech.controlcore.fakes;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerData;

public final class FakePlayerData implements PlayerData {

    private final Map<PlayerId, Map<String, String>> values = new ConcurrentHashMap<>();
    public int flushes;
    public RuntimeException putThrows;
    public RuntimeException flushThrows;
    public Error flushFails;
    public volatile java.util.function.Consumer<String> onGet;

    @Override
    public Optional<String> get(PlayerId player, String key) {
        var hook = onGet;
        if (hook != null) {
            hook.accept(key);
        }
        return Optional.ofNullable(values.getOrDefault(player, Map.of()).get(key));
    }

    @Override
    public void put(PlayerId player, String key, String value) {
        if (putThrows != null) {
            throw putThrows;
        }
        values.computeIfAbsent(player, id -> new ConcurrentHashMap<>()).put(key, value);
    }

    @Override
    public void remove(PlayerId player, String key) {
        Map<String, String> stored = values.get(player);
        if (stored != null) {
            stored.remove(key);
        }
    }

    @Override
    public java.util.Set<String> keys(PlayerId player) {
        return java.util.Set.copyOf(values.getOrDefault(player, Map.of()).keySet());
    }

    @Override
    public boolean writable() {
        return true;
    }

    @Override
    public boolean flush() {
        flushes++;
        if (flushThrows != null) {
            throw flushThrows;
        }
        if (flushFails != null) {
            throw flushFails;
        }
        return true;
    }

    @Override
    public Map<PlayerId, Map<String, String>> all() {
        Map<PlayerId, Map<String, String>> copy = new HashMap<>();
        values.forEach((player, stored) -> copy.put(player, Map.copyOf(stored)));
        return copy;
    }
}
