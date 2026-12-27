package net.ofatech.controlcore.fakes;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;
import net.ofatech.controlcore.domain.ports.config.LayerValues;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.SettingLayers;

public final class FakeSettingLayers implements SettingLayers {

    public final Map<SettingId, LayerValues> values = new ConcurrentHashMap<>();
    public int flushes;
    public boolean flushFails;
    public boolean copyFails;
    public List<OwnFiles.Problem> problems = List.of();

    public Optional<String> get(SettingId id, SettingLayer layer, String world) {
        LayerValues current = values.get(id);
        if (current == null) {
            return Optional.empty();
        }
        return switch (layer) {
            case WORLD -> Optional.ofNullable(current.world().get(world));
            case SERVER -> current.server();
            default -> Optional.empty();
        };
    }

    @Override
    public boolean hasWorldValue(SettingId id) {
        LayerValues current = values.get(id);
        return current != null && !current.world().isEmpty();
    }

    @Override
    public List<OwnFiles.Problem> problems() {
        return problems;
    }

    @Override
    public boolean put(SettingId id, SettingLayer layer, String world, String value) {
        if (copyFails || flushFails) {
            return false;
        }
        LayerValues current = values.computeIfAbsent(id, key -> new LayerValues(new TreeMap<>(), Optional.empty()));
        Map<String, String> worlds = new TreeMap<>(current.world());
        Optional<String> server = current.server();
        boolean changed;
        if (layer == SettingLayer.WORLD) {
            changed = !value.equals(worlds.put(world, value));
        } else if (layer == SettingLayer.SERVER) {
            changed = !value.equals(server.orElse(null));
            server = Optional.of(value);
        } else {
            return false;
        }
        if (!changed) {
            return true;
        }
        values.put(id, new LayerValues(worlds, server));
        return true;
    }

    @Override
    public boolean remove(SettingId id, SettingLayer layer, String world) {
        if (copyFails || flushFails) {
            return false;
        }
        LayerValues current = values.get(id);
        if (current == null) {
            return false;
        }
        Map<String, String> worlds = new TreeMap<>(current.world());
        Optional<String> server = current.server();
        boolean changed;
        if (layer == SettingLayer.WORLD) {
            changed = worlds.remove(world) != null;
        } else if (layer == SettingLayer.SERVER) {
            changed = server.isPresent();
            server = Optional.empty();
        } else {
            return false;
        }
        if (!changed) {
            return true;
        }
        if (worlds.isEmpty() && !server.isPresent()) {
            values.remove(id);
        } else {
            values.put(id, new LayerValues(worlds, server));
        }
        return true;
    }

    @Override
    public Map<SettingId, LayerValues> all() {
        return Map.copyOf(values);
    }

    @Override
    public boolean flush() {
        flushes++;
        return !flushFails;
    }
}
