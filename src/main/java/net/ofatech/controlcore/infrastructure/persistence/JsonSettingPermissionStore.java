package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.ofatech.controlcore.application.settings.SettingsPermissions;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.SettingPermissionStore;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class JsonSettingPermissionStore implements SettingPermissionStore, OwnFile {

    private static final String ADMINS = "ofatech.controlcore." + SettingsPermissions.ADMIN;

    private final JsonFile file;
    private static final Pattern TIME = Pattern.compile("\\d+");

    private final Log log;
    // Set once, while the store is made.
    private Path movedAside;
    private boolean folderUnlisted;
    private final Map<String, SettingPermission> rules = new TreeMap<>();
    // The file as read, so entries and fields we don't know are written back unchanged.
    private final Map<String, JsonElement> entries = new TreeMap<>();

    public JsonSettingPermissionStore(Path file, Log log) {
        this(file, log, Files::list);
    }

    /** @param list lists a folder; a test makes it fail */
    JsonSettingPermissionStore(Path file, Log log, Lister list) {
        this.file = new JsonFile(
                file,
                log,
                "setting permissions",
                "Until it is repaired and the server restarted, only admins can see and change settings",
                true,
                true);
        this.log = log;
        load();
        if (this.file.problem().isEmpty() && Files.notExists(file)) {
            lookForCopies(list);
        }
    }

    /** {@link Files#list} that a test can replace. */
    @FunctionalInterface
    interface Lister {
        Stream<Path> list(Path folder) throws IOException;
    }

    @Override
    public Optional<OwnFiles.Problem> problem() {
        Optional<OwnFiles.Problem> own = file.problem();
        if (own.isPresent()) {
            return own;
        }
        // Nothing was moved by us now, so there is no "kept as" for Saves to name.
        return movedAside != null || folderUnlisted
                ? Optional.of(new OwnFiles.Problem(file.path(), Optional.empty()))
                : Optional.empty();
    }

    @Override
    public boolean unreadable() {
        return problem().isPresent();
    }

    @Override
    public Optional<Path> movedAside() {
        return Optional.ofNullable(movedAside);
    }

    @Override
    public Optional<OwnFiles.Newer> madeByNewer() {
        return file.problem().flatMap(OwnFiles.Problem::newer);
    }

    @Override
    public boolean folderUnlisted() {
        return folderUnlisted;
    }

    /** A version up to 0.22.2 moved a damaged file aside and started with no rules; without the file that is a lock. */
    private void lookForCopies(Lister list) {
        String prefix = file.path().getFileName() + ".broken-";
        try (Stream<Path> names = list.list(file.path().toAbsolutePath().getParent())) {
            List<Path> copies = names.filter(path -> path.getFileName()
                                    .toString()
                                    .startsWith(prefix)
                            && TIME.matcher(path.getFileName().toString().substring(prefix.length()))
                                    .matches()
                            && Files.isRegularFile(path))
                    .sorted(Comparator.comparing((Path path) ->
                                    new BigInteger(path.getFileName().toString().substring(prefix.length())))
                            .thenComparing(path -> path.getFileName().toString()))
                    .toList();
            if (!copies.isEmpty()) {
                movedAside = copies.get(copies.size() - 1);
                log.warn(file.path() + " is missing, and " + movedAside + " is the newest of " + copies.size()
                        + " copies left by ControlCore 0.22.2 or older when it moved a damaged file aside. Until"
                        + " this is ended, only admins can see and change settings. The copy is not changed, moved or"
                        + " deleted. To end it, either repair the copy and rename it to "
                        + file.path().getFileName()
                        + ", or write {} into " + file.path().getFileName()
                        + " to start with no rules (the old rules are gone), then restart the server. Deleting the"
                        + " copies also ends it at the next start");
            }
        } catch (NoSuchFileException none) {
            // No folder yet: a new server.
        } catch (IOException | UncheckedIOException | SecurityException e) {
            folderUnlisted = true;
            log.error(
                    "The folder of " + file.path() + " could not be listed to look for copies of it that an older"
                            + " version moved aside, so it is counted as damaged. Until this is ended, only admins can"
                            + " see and change settings. Make the folder readable and restart the server; a readable "
                            + file.path().getFileName() + " also ends it",
                    e);
        }
    }

    @Override
    public synchronized Map<String, SettingPermission> all() {
        return Map.copyOf(new TreeMap<>(rules));
    }

    @Override
    public synchronized boolean put(String target, SettingPermission rule) {
        if (movedAside != null || folderUnlisted) {
            return false;
        }
        if (rule.isInherit() && !rules.containsKey(target) && !unreadable()) {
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
            Map<String, String> names = new HashMap<>();
            Set<String> closedView = new HashSet<>();
            Set<String> closedEdit = new HashSet<>();
            stored.forEach((target, value) -> {
                if (value.isJsonNull() || target.isBlank()) {
                    return;
                }
                SettingPermission view = side(value, "view");
                SettingPermission edit = side(value, "edit");
                // Nothing from the value is logged: it may hold a secret.
                if (view == null || edit == null) {
                    log.warn("Cannot read the setting permission '" + target + "' in " + file.path()
                            + ": expected a view and an edit permission. What cannot be read is for only admins,"
                            + " and so is changing when seeing cannot be read, until it is repaired");
                }
                String key = normalized(target);
                // Changing includes seeing, and another spelling of the name must not open what cannot be read.
                if (view == null) {
                    closedView.add(key);
                }
                if (view == null || edit == null) {
                    closedEdit.add(key);
                }
                String other = names.put(key, target);
                if (other != null && closedEdit.contains(key)) {
                    log.warn("'" + other + "' and '" + target + "' in " + file.path()
                            + " are the same rule and one cannot be read: only admins until it is repaired");
                }
                SettingPermission rule = SettingPermission.of(
                        closedView.contains(key) ? ADMINS : view.view().orElse(null),
                        closedEdit.contains(key) ? ADMINS : edit.edit().orElse(null));
                if (!rule.isInherit()) {
                    rules.put(key, rule);
                }
            });
        });
    }

    private static String normalized(String target) {
        return target.strip().toLowerCase(Locale.ROOT);
    }

    /** A list with one text was always read as that text. */
    static JsonElement unwrapped(JsonElement node) {
        return node.isJsonArray() && node.getAsJsonArray().size() == 1
                ? node.getAsJsonArray().get(0)
                : node;
    }

    /** One side of a saved rule, as both sides of the answer; null when it cannot be read. */
    private static SettingPermission side(JsonElement value, String name) {
        if (!(value instanceof JsonObject entry)) {
            return null;
        }
        JsonElement node = entry.get(name);
        node = node == null ? null : unwrapped(node);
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
