package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;
import net.ofatech.controlcore.domain.ports.config.LayerValues;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.SettingLayers;
import net.ofatech.controlcore.domain.ports.system.Log;

/**
 * The values stored per layer in {@code SettingLayers.json}: a value for each world, and one server default for
 * each layered setting. Player values keep living with the player's data, as before. The file is written like
 * the other settings stores (a temp file, then a move), keeps a {@code saveVersion} from the start, sets a
 * damaged file aside and never overwrites it, and leaves a newer-format file in place while reads fall back.
 */
public final class JsonSettingLayers implements SettingLayers, OwnFile {

    private static final String WORLD = "world";
    private static final String SERVER = "server";

    private final JsonFile file;
    private final Log log;
    // The file as read, so entries we do not know are written back unchanged.
    private final Map<String, JsonElement> entries = new TreeMap<>();
    // Values by setting id, parsed from the file.
    private final Map<SettingId, LayerValues> values = new ConcurrentHashMap<>();
    private volatile boolean dirty;

    public JsonSettingLayers(Path file, Log log) {
        this.file = new JsonFile(file, log, "setting layers", null, true, false);
        this.log = log;
        load();
    }

    @Override
    public List<OwnFiles.Problem> problems() {
        return problem().stream().toList();
    }

    @Override
    public Optional<OwnFiles.Problem> problem() {
        return file.problem();
    }

    @Override
    public Optional<String> get(SettingId id, SettingLayer layer, String world) {
        LayerValues layerValues = values.get(id);
        if (layerValues == null) {
            return Optional.empty();
        }
        return switch (layer) {
            case PLAYER, DEFAULT -> Optional.empty();
            case WORLD -> Optional.ofNullable(layerValues.world().get(world));
            case SERVER -> layerValues.server();
        };
    }

    @Override
    public synchronized boolean put(SettingId id, SettingLayer layer, String world, String value) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(layer, "layer");
        Objects.requireNonNull(value, "value");
        Optional<String> before = storedLayer(id, layer, world);
        boolean changed = switch (layer) {
            case WORLD -> putWorld(id, world, value);
            case SERVER -> putServer(id, value);
            default -> false;
        };
        if (!changed) {
            return true;
        }
        return commit(id, layer, world, before);
    }

    @Override
    public synchronized boolean remove(SettingId id, SettingLayer layer, String world) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(layer, "layer");
        Optional<String> before = storedLayer(id, layer, world);
        if (layer == SettingLayer.WORLD && before.isPresent() && !file.keepCopyBeforeRemoval()) {
            return false;
        }
        boolean changed = switch (layer) {
            case WORLD -> removeWorld(id, world);
            case SERVER -> removeServer(id);
            default -> false;
        };
        if (!changed) {
            return true;
        }
        return commit(id, layer, world, before);
    }

    @Override
    public boolean hasWorldValue(SettingId id) {
        LayerValues current = values.get(id);
        return current != null && !current.world().isEmpty();
    }

    @Override
    public Map<SettingId, LayerValues> all() {
        return Map.copyOf(values);
    }

    @Override
    public synchronized boolean flush() {
        if (!dirty) {
            return true;
        }
        boolean ok = file.writeAsRead(entriesToWrite());
        if (ok) {
            dirty = false;
        }
        return ok;
    }

    /** Writes the file; puts the memory back as it was when the file could not be written over. */
    private boolean commit(SettingId id, SettingLayer layer, String world, Optional<String> before) {
        dirty = true;
        if (!flush()) {
            if (before.isPresent()) {
                putLayerValue(
                        id, layer == SettingLayer.WORLD ? world : null, before.get(), layer == SettingLayer.WORLD);
            } else {
                putLayerValue(id, layer == SettingLayer.WORLD ? world : null, null, layer == SettingLayer.WORLD);
            }
            return false;
        }
        return true;
    }

    private void load() {
        file.<Map<String, JsonElement>>read(JsonFile.AS_READ_TYPE).ifPresent(stored -> {
            entries.putAll(stored);
            stored.forEach((key, element) -> SettingId.parse(key)
                    .onSuccess(id -> readSetting(id, element))
                    .onFailure(error ->
                            log.warn("Ignoring '" + key + "' in " + file.path() + ": " + error.description())));
        });
    }

    private void readSetting(SettingId id, JsonElement element) {
        if (!element.isJsonObject()) {
            log.warn("Ignoring '" + id + "' in " + file.path() + ": it is not a set of layers");
            return;
        }
        JsonObject object = element.getAsJsonObject();
        Map<String, String> worlds = new TreeMap<>();
        JsonElement worldElement = object.get(WORLD);
        if (worldElement != null && worldElement.isJsonObject()) {
            worldElement.getAsJsonObject().entrySet().forEach(entry -> {
                if (entry.getValue().isJsonPrimitive()) {
                    worlds.put(entry.getKey(), entry.getValue().getAsString());
                } else {
                    log.warn("Ignoring '" + id + "." + WORLD + "." + entry.getKey() + "' in " + file.path()
                            + ": it is not a single value");
                }
            });
        }
        Optional<String> server = Optional.empty();
        JsonElement serverElement = object.get(SERVER);
        if (serverElement != null && serverElement.isJsonPrimitive()) {
            server = Optional.of(serverElement.getAsString());
        } else if (serverElement != null && !serverElement.isJsonNull()) {
            log.warn("Ignoring '" + id + "." + SERVER + "' in " + file.path() + ": it is not a single value");
        }
        values.put(id, new LayerValues(Map.copyOf(worlds), server));
    }

    private Map<String, JsonElement> entriesToWrite() {
        Map<String, JsonElement> out = new TreeMap<>(entries);
        values.forEach((id, layerValues) -> out.put(id.toString(), entry(id, layerValues)));
        return out;
    }

    private JsonObject entry(SettingId id, LayerValues layerValues) {
        JsonElement existing = entries.get(id.toString());
        JsonObject object = existing != null && existing.isJsonObject()
                ? existing.getAsJsonObject().deepCopy()
                : new JsonObject();
        // Only the single values are ours; anything else a newer or hand-edited file holds here stays.
        JsonElement had = object.get(WORLD);
        JsonObject worlds = had != null && had.isJsonObject() ? had.getAsJsonObject() : new JsonObject();
        worlds.entrySet().removeIf(entry -> entry.getValue().isJsonPrimitive());
        layerValues.world().forEach(worlds::addProperty);
        if (had == null || had.isJsonObject() || !layerValues.world().isEmpty()) {
            object.add(WORLD, worlds);
        }
        if (object.get(SERVER) instanceof JsonPrimitive) {
            object.remove(SERVER);
        }
        layerValues.server().ifPresent(value -> object.add(SERVER, new JsonPrimitive(value)));
        return object;
    }

    private Optional<String> storedLayer(SettingId id, SettingLayer layer, String world) {
        LayerValues layerValues = values.get(id);
        if (layerValues == null) {
            return Optional.empty();
        }
        return switch (layer) {
            case WORLD -> Optional.ofNullable(layerValues.world().get(world));
            case SERVER -> layerValues.server();
            default -> Optional.empty();
        };
    }

    private boolean putWorld(SettingId id, String world, String value) {
        return putLayerValue(id, world, value, true);
    }

    private boolean putServer(SettingId id, String value) {
        return putLayerValue(id, null, value, false);
    }

    private boolean removeWorld(SettingId id, String world) {
        return putLayerValue(id, world, null, true);
    }

    private boolean removeServer(SettingId id) {
        return putLayerValue(id, null, null, false);
    }

    private boolean putLayerValue(SettingId id, String world, String value, boolean isWorld) {
        LayerValues current = values.get(id);
        Map<String, String> worlds = current == null ? new TreeMap<>() : new TreeMap<>(current.world());
        Optional<String> server = current == null ? Optional.empty() : current.server();
        boolean changed;
        if (isWorld) {
            if (value == null) {
                changed = worlds.remove(world) != null;
            } else {
                changed = !value.equals(worlds.put(world, value));
            }
        } else if (value == null) {
            changed = server.isPresent();
            server = Optional.empty();
        } else {
            changed = !value.equals(server.orElse(null));
            server = Optional.of(value);
        }
        if (!changed) {
            return false;
        }
        LayerValues layerValues = new LayerValues(worlds, server);
        JsonObject object = entry(id, layerValues);
        if (worlds.isEmpty() && server.isEmpty()) {
            values.remove(id);
        } else {
            values.put(id, layerValues);
        }
        if (object.size() == 1 && object.get(WORLD) instanceof JsonObject left && left.isEmpty()) {
            entries.remove(id.toString());
        } else {
            entries.put(id.toString(), object);
        }
        return true;
    }
}
