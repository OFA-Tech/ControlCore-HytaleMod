package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.SettingStore;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class JsonSettingStore implements SettingStore, OwnFile {

    private final JsonFile file;
    private final Log log;
    private final Map<SettingId, String> values = new ConcurrentHashMap<>();
    // The file as read, so entries we don't know are written back unchanged.
    private final Map<String, JsonElement> entries = new TreeMap<>();
    private volatile boolean dirty;

    public JsonSettingStore(Path file, Log log) {
        this.file = new JsonFile(file, log, "settings", null, true, false);
        this.log = log;
        load();
    }

    @Override
    public Optional<OwnFiles.Problem> problem() {
        return file.problem();
    }

    @Override
    public Optional<String> get(SettingId id) {
        return Optional.ofNullable(values.get(id));
    }

    @Override
    public synchronized void put(SettingId id, String value) {
        if (!value.equals(values.put(id, value))) {
            forget(id);
            entries.put(id.toString(), new JsonPrimitive(value));
        }
        dirty = true;
    }

    @Override
    public synchronized void remove(SettingId id) {
        if (values.remove(id) != null) {
            forget(id);
            dirty = true;
        }
    }

    private void forget(SettingId id) {
        entries.keySet().removeIf(key -> SettingId.parse(key).map(id::equals).orElse(false));
    }

    @Override
    public Map<SettingId, String> all() {
        return Map.copyOf(values);
    }

    @Override
    public synchronized void flush() {
        if (!dirty) {
            return;
        }
        dirty = false;
        if (!file.writeAsRead(entries)) {
            dirty = true;
        }
    }

    private void load() {
        file.<Map<String, JsonElement>>read(JsonFile.AS_READ_TYPE).ifPresent(stored -> {
            entries.putAll(stored);
            stored.forEach((key, value) -> SettingId.parse(key)
                    .onSuccess(id -> {
                        if (value.isJsonPrimitive()) {
                            values.put(id, value.getAsString());
                        } else if (!value.isJsonNull()) {
                            log.warn("Ignoring '" + key + "' in " + file.path() + ": it is not a single value");
                        }
                    })
                    .onFailure(error ->
                            log.warn("Ignoring '" + key + "' in " + file.path() + ": " + error.description())));
        });
    }
}
