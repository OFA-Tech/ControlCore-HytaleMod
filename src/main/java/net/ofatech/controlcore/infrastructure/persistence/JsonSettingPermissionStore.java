package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.ofatech.controlcore.application.settings.SettingsPermissions;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.SettingPermissionStore;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class JsonSettingPermissionStore implements SettingPermissionStore, OwnFile {

    private static final String ADMINS = "ofatech.controlcore." + SettingsPermissions.ADMIN;

    private final JsonFile file;
    private final Log log;
    private final Map<String, SettingPermission> rules = new TreeMap<>();
    // The file as read, so entries and fields we don't know are written back unchanged.
    private final Map<String, JsonElement> entries = new TreeMap<>();

    public JsonSettingPermissionStore(Path file, Log log) {
        this.file = new JsonFile(file, log, "setting permissions");
        this.log = log;
        load();
    }

    @Override
    public Optional<OwnFiles.Problem> problem() {
        return file.problem();
    }

    @Override
    public synchronized Map<String, SettingPermission> all() {
        return Map.copyOf(new TreeMap<>(rules));
    }

    @Override
    public synchronized boolean put(String target, SettingPermission rule) {
        if (rule.isInherit() && !rules.containsKey(target)) {
            return true;
        }
        Map<String, JsonElement> updated = new TreeMap<>(entries);
        JsonObject written = new JsonObject();
        updated.entrySet().removeIf(entry -> {
            if (!normalized(entry.getKey()).equals(target)) {
                return false;
            }
            if (entry.getValue() instanceof JsonObject old) {
                old.deepCopy().entrySet().forEach(field -> written.add(field.getKey(), field.getValue()));
            }
            return true;
        });
        written.remove("view");
        written.remove("edit");
        rule.view().ifPresent(node -> written.addProperty("view", node));
        rule.edit().ifPresent(node -> written.addProperty("edit", node));
        if (written.size() > 0) {
            updated.put(target, written);
        }
        if (!file.writeAsRead(updated)) {
            return false;
        }
        entries.clear();
        entries.putAll(updated);
        if (rule.isInherit()) {
            rules.remove(target);
        } else {
            rules.put(target, rule);
        }
        return true;
    }

    private void load() {
        file.<Map<String, JsonElement>>read(JsonFile.AS_READ_TYPE).ifPresent(stored -> {
            entries.putAll(stored);
            stored.forEach((target, value) -> {
                if (value.isJsonNull() || target.isBlank()) {
                    return;
                }
                SettingPermission view = side(value, "view");
                SettingPermission edit = side(value, "edit");
                // Nothing from the value is logged: it may hold a secret.
                if (view == null || edit == null) {
                    log.warn("Cannot read the setting permission '" + target + "' in " + file.path()
                            + ": expected a view and an edit permission. What cannot be read is for only admins"
                            + " until it is repaired");
                }
                SettingPermission rule = SettingPermission.of(
                        view == null ? ADMINS : view.view().orElse(null),
                        edit == null ? ADMINS : edit.edit().orElse(null));
                if (!rule.isInherit()) {
                    rules.put(normalized(target), rule);
                }
            });
        });
    }

    private static String normalized(String target) {
        return target.strip().toLowerCase(Locale.ROOT);
    }

    /** One side of a saved rule, as both sides of the answer; null when it cannot be read. */
    private static SettingPermission side(JsonElement value, String name) {
        if (!(value instanceof JsonObject entry)) {
            return null;
        }
        JsonElement node = entry.get(name);
        // A list with one text was always read as that text.
        if (node != null && node.isJsonArray() && node.getAsJsonArray().size() == 1) {
            node = node.getAsJsonArray().get(0);
        }
        if (node == null || node.isJsonNull()) {
            return SettingPermission.INHERIT;
        }
        if (!node.isJsonPrimitive()) {
            return null;
        }
        try {
            return SettingPermission.of(node.getAsString());
        } catch (RuntimeException invalid) {
            return null;
        }
    }
}
