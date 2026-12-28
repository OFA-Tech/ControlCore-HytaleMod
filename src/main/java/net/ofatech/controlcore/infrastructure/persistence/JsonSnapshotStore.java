package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import net.ofatech.controlcore.domain.model.keys.CustomKeyBind;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.model.snapshot.RefusedSnapshot;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.domain.ports.config.LayerValues;
import net.ofatech.controlcore.domain.ports.config.SnapshotStore;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class JsonSnapshotStore implements SnapshotStore {

    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String SUFFIX = ".json";

    private final Path folder;
    private final Log log;
    private final Set<String> warned = new HashSet<>();

    public JsonSnapshotStore(Path folder, Log log) {
        this.folder = folder;
        this.log = log;
    }

    @Override
    public synchronized List<Snapshot> all() {
        List<Snapshot> snapshots = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return snapshots;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder, "*" + SUFFIX)) {
            for (Path file : stream) {
                read(file).ifPresent(snapshots::add);
            }
        } catch (IOException e) {
            log.error("Could not list snapshots in " + folder, e);
        }
        snapshots.sort(Comparator.comparing(Snapshot::createdAt).reversed().thenComparing(Snapshot::name));
        return snapshots;
    }

    @Override
    public synchronized Optional<Snapshot> find(String name) {
        Path file = folder.resolve(name + SUFFIX);
        return Files.isRegularFile(file) ? read(file) : Optional.empty();
    }

    @Override
    public synchronized List<RefusedSnapshot> refused() {
        List<RefusedSnapshot> refused = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return refused;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder, "*" + SUFFIX)) {
            for (Path file : stream) {
                refusal(file).ifPresent(refused::add);
            }
        } catch (IOException e) {
            log.error("Could not list snapshots in " + folder, e);
        }
        refused.sort(Comparator.comparing(RefusedSnapshot::name));
        return refused;
    }

    @Override
    public synchronized Optional<RefusedSnapshot> refused(String name) {
        Path file = folder.resolve(name + SUFFIX);
        return Snapshot.validName(name).isSuccess() && Files.isRegularFile(file) ? refusal(file) : Optional.empty();
    }

    @Override
    public synchronized Result<Snapshot> save(Snapshot snapshot) {
        Path file = folder.resolve(snapshot.name() + SUFFIX);
        if (refused(snapshot.name()).isPresent()) {
            return Result.failure(Error.failure(
                    "Snapshots.WriteFailed", "Did not replace " + file.getFileName() + ": it is not loaded"));
        }
        if (new JsonFile(file, log, "snapshot").replace(FileForm.of(snapshot), FileForm.class)) {
            return Result.success(snapshot);
        }
        return Result.failure(Error.failure("Snapshots.WriteFailed", "Could not write " + file.getFileName()));
    }

    @Override
    public synchronized boolean delete(String name) {
        if (refused(name).isPresent()) {
            return false;
        }
        try {
            return Files.deleteIfExists(folder.resolve(name + SUFFIX));
        } catch (IOException e) {
            log.error("Could not delete snapshot " + name, e);
            return false;
        }
    }

    private Optional<Snapshot> read(Path file) {
        String fileName = file.getFileName().toString();
        String name = fileName.substring(0, fileName.length() - SUFFIX.length());
        if (Snapshot.validName(name).isFailure()) {
            log.warn("Skipped snapshot file " + fileName + ": the name must be 1 to 40 letters, digits, - or _");
            return Optional.empty();
        }
        if (refusal(file).isPresent()) {
            return Optional.empty();
        }
        try {
            FileForm form = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), FileForm.class);
            return Optional.of(form.toSnapshot(name));
        } catch (IOException
                | JsonParseException
                | DateTimeParseException
                | IllegalArgumentException
                | NullPointerException e) {
            // Not the message: it quotes the file.
            log.warn("Skipped unreadable snapshot " + fileName + ": "
                    + e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /** Looks at the file's own words only; nothing in it is used. A file that cannot be read is not refused here. */
    private Optional<RefusedSnapshot> refusal(Path file) {
        String fileName = file.getFileName().toString();
        String name = fileName.substring(0, fileName.length() - SUFFIX.length());
        if (Snapshot.validName(name).isFailure()) {
            return Optional.empty();
        }
        JsonObject object;
        try {
            object = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
        } catch (IOException | JsonParseException e) {
            return Optional.empty();
        }
        if (object == null) {
            return Optional.empty();
        }
        Optional<RefusedSnapshot> refused = newerFormat(name, object).or(() -> unknownParts(name, object));
        refused.ifPresent(found -> {
            if (warned.add(found.name() + " " + found.why() + " " + found.detail())) {
                log.warn("Snapshot " + fileName + " is not loaded and was left as it is: "
                        + (found.why() == RefusedSnapshot.Why.NEWER_FORMAT
                                ? "file format " + found.detail() + " is newer than " + Snapshot.FORMAT
                                : "unknown part(s) " + found.detail()));
            }
        });
        return refused;
    }

    private static Optional<RefusedSnapshot> newerFormat(String name, JsonObject object) {
        JsonElement format = object.get("format");
        if (format != null
                && format.isJsonPrimitive()
                && format.getAsJsonPrimitive().isNumber()) {
            int number = format.getAsInt();
            if (number > Snapshot.FORMAT) {
                return Optional.of(
                        new RefusedSnapshot(name, RefusedSnapshot.Why.NEWER_FORMAT, Integer.toString(number)));
            }
        }
        return Optional.empty();
    }

    private static Optional<RefusedSnapshot> unknownParts(String name, JsonObject object) {
        JsonElement parts = object.get("parts");
        if (parts == null || !parts.isJsonArray()) {
            return Optional.empty();
        }
        List<String> unknown = new ArrayList<>();
        for (JsonElement part : parts.getAsJsonArray()) {
            String text = part.isJsonPrimitive() ? part.getAsString() : part.toString();
            if (Snapshot.Part.of(text).isEmpty()) {
                unknown.add(text);
            }
        }
        return unknown.isEmpty()
                ? Optional.empty()
                : Optional.of(new RefusedSnapshot(name, RefusedSnapshot.Why.UNKNOWN_PART, String.join(", ", unknown)));
    }

    private static final class Rule {
        private String view;
        private String edit;
    }

    private record LayerForm(Map<String, String> world, String server) {
        LayerValues toValues() {
            return new LayerValues(world == null ? Map.of() : world, Optional.ofNullable(server));
        }
    }

    static final class FileForm {
        private int format = Snapshot.FORMAT;
        private String createdAt;
        private String createdBy;
        private List<String> parts;
        private List<String> mods;
        private Map<String, String> config;
        private Map<String, String> settings;
        private Map<String, LayerForm> settingLayers;
        private Map<String, String> serverKeys;
        private List<CustomKeyBind> customBinds;
        private Map<String, String> gameActions;
        private Map<String, Rule> permissions;
        private Map<String, Boolean> modsEnabled;
        private Map<String, Map<String, String>> players;
        private JsonAnnouncementStore.FileForm announcements;
        private boolean profile;
        private boolean partial;
        private boolean imported;

        static FileForm of(Snapshot snapshot) {
            FileForm form = new FileForm();
            form.createdAt = snapshot.createdAt().toString();
            form.createdBy = snapshot.createdBy();
            form.parts = snapshot.parts().stream().map(Snapshot.Part::id).toList();
            form.mods = snapshot.mods().stream().sorted().toList();
            form.config = sorted(snapshot.config());
            form.settings = sorted(snapshot.settings());
            snapshot.settingLayers().ifPresent(values -> {
                form.settingLayers = new TreeMap<>();
                values.forEach((id, layers) -> form.settingLayers.put(
                        id,
                        new LayerForm(sorted(layers.world()), layers.server().orElse(null))));
            });
            form.serverKeys = sorted(snapshot.serverKeys());
            form.customBinds = snapshot.customBinds();
            form.gameActions = snapshot.gameActions()
                    .<Map<String, String>>map(TreeMap::new)
                    .orElse(null);
            form.permissions = new TreeMap<>();
            snapshot.permissions().forEach((target, rule) -> {
                Rule stored = new Rule();
                stored.view = rule.view().orElse(null);
                stored.edit = rule.edit().orElse(null);
                form.permissions.put(target, stored);
            });
            form.modsEnabled = new TreeMap<>(snapshot.modsEnabled());
            form.players = new TreeMap<>();
            snapshot.players().forEach((player, values) -> form.players.put(player, sorted(values)));
            form.announcements = snapshot.announcements()
                    .map(JsonAnnouncementStore.FileForm::of)
                    .orElse(null);
            form.profile = snapshot.profile();
            form.partial = snapshot.partial();
            form.imported = snapshot.imported();
            return form;
        }

        Snapshot toSnapshot(String name) {
            Set<Snapshot.Part> partSet = EnumSet.noneOf(Snapshot.Part.class);
            if (parts != null) {
                parts.forEach(text -> Snapshot.Part.of(text).ifPresent(partSet::add));
            }
            Map<String, SettingPermission> rules = new LinkedHashMap<>();
            if (permissions != null) {
                permissions.forEach((target, rule) -> rules.put(
                        target, SettingPermission.INHERIT.withView(rule.view).withEdit(rule.edit)));
            }
            return new Snapshot(
                    name,
                    createdAt == null ? Instant.EPOCH : Instant.parse(createdAt),
                    createdBy,
                    partSet,
                    mods == null ? Set.of() : Set.copyOf(mods),
                    config,
                    settings,
                    serverKeys,
                    customBinds,
                    Optional.ofNullable(gameActions),
                    rules,
                    modsEnabled,
                    players,
                    Optional.ofNullable(announcements).map(JsonAnnouncementStore.FileForm::toAnnouncements),
                    profile,
                    partial,
                    Optional.ofNullable(settingLayers).map(values -> {
                        Map<String, LayerValues> parsed = new TreeMap<>();
                        values.forEach((id, layers) -> parsed.put(id, layers.toValues()));
                        return parsed;
                    }),
                    imported);
        }

        private static Map<String, String> sorted(Map<String, String> values) {
            return new TreeMap<>(values);
        }
    }
}
