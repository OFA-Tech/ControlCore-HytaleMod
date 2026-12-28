package net.ofatech.controlcore.application.snapshot;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.keys.CustomKeyBind;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot.Part;
import net.ofatech.controlcore.domain.model.snapshot.SnapshotsView;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.CustomKeyBindStore;
import net.ofatech.controlcore.domain.ports.config.SnapshotStore;
import net.ofatech.controlcore.domain.ports.config.SnapshotTemplates;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** Snapshots as files for another server. An import only saves a snapshot; restoring it is the usual restore. */
public final class TemplateService {

    private static final Pattern LOCAL_PATH = Pattern.compile("directory|folder|path");
    private static final Pattern PLAYER_ID = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    /** Never taken from a file: a stranger's could give rights, turn mods off or write players' data. */
    private static final Set<Part> NEVER_IMPORTED = EnumSet.of(Part.PERMISSIONS, Part.MODS, Part.PLAYERS);

    private final SnapshotService snapshots;
    private final SnapshotStore store;
    private final SnapshotTemplates files;
    private final SettingsRegistry settings;
    private final CustomKeyBindStore customBinds;
    private final Clock clock;
    private final ChangeRecorder history;
    private final Log log;

    public TemplateService(
            SnapshotService snapshots,
            SnapshotStore store,
            SnapshotTemplates files,
            SettingsRegistry settings,
            CustomKeyBindStore customBinds,
            Clock clock,
            ChangeRecorder history,
            Log log) {
        this.snapshots = snapshots;
        this.store = store;
        this.files = files;
        this.settings = settings;
        this.customBinds = customBinds;
        this.clock = clock;
        this.history = history;
        this.log = log;
    }

    /** Empty {@code parts} means all the snapshot holds but players. Returns the file's name. */
    public Result<String> export(
            String rawName, Set<Part> parts, Set<String> mods, Optional<PlayerId> who, Actor actor) {
        if (!mayUse(who)) {
            return forbidden();
        }
        return snapshots.find(rawName).flatMap(snapshot -> {
            Set<Part> wanted = EnumSet.noneOf(Part.class);
            wanted.addAll(parts.isEmpty() ? snapshot.parts() : parts);
            if (parts.isEmpty()) {
                wanted.remove(Part.PLAYERS);
            }
            if (wanted.contains(Part.PLAYERS)) {
                return refuse("Snapshots.TemplatePlayers", "players", "Players' own settings are never exported.");
            }
            Set<String> named = wanted.contains(Part.SETTINGS) ? lower(mods) : Set.of();
            if (wanted.contains(Part.SETTINGS) && named.isEmpty()) {
                return refuse(
                        "Snapshots.TemplateMods",
                        "mods",
                        "Name the mods whose settings go in the file: settings:<mod>/<mod>. Their settings may hold"
                                + " keys, so read the file before you share it.");
            }
            if (!snapshot.parts().containsAll(wanted) || !lower(snapshot.mods()).containsAll(named)) {
                return refuse("Snapshots.TemplateNotHeld", "not_held", "That snapshot does not hold all of those.");
            }
            return files.write(forExport(snapshot, wanted, named)).map(file -> {
                history.record(ChangeRecord.Kind.SNAPSHOT_FILE, snapshot.name(), "", "exported", false);
                log.info(actor.name() + " exported snapshot " + snapshot.name() + " to " + file);
                return file;
            });
        });
    }

    public Result<SnapshotsView.Preview> preview(String file, Optional<PlayerId> who, Translator tr) {
        if (!mayUse(who)) {
            return forbidden();
        }
        return files.read(file).map(read -> {
            Snapshot content = read.content();
            Snapshot kept = forImport(content, content.name());
            SnapshotsView.Preview diff = snapshots.preview(snapshots.differences(kept, tr, who), tr);
            List<String> lines = new ArrayList<>();
            String dropped = content.parts().stream()
                    .filter(NEVER_IMPORTED::contains)
                    .map(Part::id)
                    .collect(Collectors.joining(", "));
            if (!dropped.isEmpty()) {
                lines.add(tr.t("controlcore.templates.dropped", "parts", dropped));
            }
            long serverBinds = content.customBinds().stream()
                    .filter(CustomKeyBind::runAsServer)
                    .count();
            if (serverBinds > 0) {
                lines.add(tr.t("controlcore.templates.server_binds", "count", serverBinds));
            }
            Set<String> installed = settings.definitions().stream()
                    .map(definition -> definition.id().namespace())
                    .collect(Collectors.toSet());
            String missing = content.mods().stream()
                    .filter(mod -> !installed.contains(mod))
                    .sorted()
                    .collect(Collectors.joining(", "));
            if (!missing.isEmpty()) {
                lines.add(tr.t("controlcore.templates.missing_mods", "mods", missing));
            }
            if (read.unknown() > 0) {
                lines.add(tr.t("controlcore.templates.unknown", "count", read.unknown()));
            }
            lines.addAll(diff.lines());
            return new SnapshotsView.Preview(diff.name(), lines, diff.changes(), diff.skipped(), diff.adminOnly());
        });
    }

    /** Saves the file as a new snapshot and returns its name. Never replaces one. */
    public Result<String> importFile(String file, String newName, Optional<PlayerId> who, Actor actor) {
        if (!mayUse(who)) {
            return forbidden();
        }
        return files.read(file)
                .flatMap(read -> Snapshot.validName(
                                newName == null || newName.isBlank()
                                        ? read.content().name()
                                        : newName)
                        .flatMap(name -> {
                            if (store.find(name).isPresent()
                                    || store.refused(name).isPresent()) {
                                return Result.failure(Error.validation(
                                        "Snapshots.TemplateExists",
                                        Text.key(
                                                        "controlcore.errors.templates.exists",
                                                        "There is already a snapshot {name}.")
                                                .with("name", name)));
                            }
                            return store.save(forImport(read.content(), name)).map(saved -> {
                                history.record(ChangeRecord.Kind.SNAPSHOT_FILE, name, "", "imported", false);
                                log.info(actor.name() + " imported " + file + " as snapshot " + name);
                                return name;
                            });
                        }));
    }

    private Snapshot forExport(Snapshot snapshot, Set<Part> wanted, Set<String> mods) {
        boolean keys = wanted.contains(Part.KEYS);
        Predicate<String> ofMods = id -> mods.contains(SettingId.of(id).namespace());
        return new Snapshot(
                snapshot.name(),
                clock.now().truncatedTo(ChronoUnit.DAYS),
                "",
                wanted,
                mods,
                only(
                        snapshot.config(),
                        id -> wanted.contains(ServerConfigEditor.isWorld(SettingId.of(id)) ? Part.WORLDS : Part.CONFIG)
                                && !LOCAL_PATH
                                        .matcher(id.toLowerCase(Locale.ROOT))
                                        .find()),
                only(snapshot.settings(), ofMods),
                keys ? snapshot.serverKeys() : Map.of(),
                keys ? snapshot.customBinds() : List.of(),
                keys ? snapshot.gameActions() : Optional.empty(),
                wanted.contains(Part.PERMISSIONS)
                        ? only(
                                snapshot.permissions(),
                                target -> !PLAYER_ID
                                        .matcher(target + snapshot.permissions().get(target))
                                        .find())
                        : Map.of(),
                wanted.contains(Part.MODS) ? snapshot.modsEnabled() : Map.of(),
                Map.of(),
                wanted.contains(Part.ANNOUNCEMENTS) ? snapshot.announcements() : Optional.empty(),
                false,
                snapshot.partial(),
                wanted.contains(Part.SETTINGS)
                        ? snapshot.settingLayers().map(layers -> only(layers, ofMods))
                        : Optional.empty());
    }

    private Snapshot forImport(Snapshot content, String name) {
        Set<Part> parts = EnumSet.noneOf(Part.class);
        parts.addAll(content.parts());
        parts.removeAll(NEVER_IMPORTED);
        // A restore reads "no mods named" as every mod, which would reset settings the file never had.
        if (content.mods().isEmpty()) {
            parts.remove(Part.SETTINGS);
        }
        List<CustomKeyBind> binds = new ArrayList<>();
        if (parts.contains(Part.KEYS)) {
            content.customBinds().stream().filter(bind -> !bind.runAsServer()).forEach(binds::add);
            // This server's own stay as they are: a restore removes the ones a snapshot lacks.
            customBinds.all().stream().filter(CustomKeyBind::runAsServer).forEach(local -> {
                binds.removeIf(bind -> bind.name().equals(local.name()));
                binds.add(local);
            });
        }
        return new Snapshot(
                name,
                clock.now(),
                "",
                parts,
                content.mods(),
                only(content.config(), id -> !isLocalPath(id)),
                content.settings(),
                content.serverKeys(),
                binds,
                content.gameActions(),
                Map.of(),
                Map.of(),
                Map.of(),
                content.announcements(),
                false,
                content.partial(),
                content.settingLayers());
    }

    private static boolean isLocalPath(String id) {
        return LOCAL_PATH.matcher(id.toLowerCase(Locale.ROOT)).find();
    }

    private boolean mayUse(Optional<PlayerId> who) {
        return snapshots.mayUse(who) && snapshots.isAdmin(who);
    }

    private static <V> Map<String, V> only(Map<String, V> values, Predicate<String> keep) {
        return values.entrySet().stream()
                .filter(entry -> keep.test(entry.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static Set<String> lower(Set<String> values) {
        return values.stream().map(value -> value.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
    }

    private static <T> Result<T> forbidden() {
        return Result.failure(Error.forbidden(
                "Snapshots.TemplateForbidden",
                Text.key("controlcore.errors.templates.forbidden", "Only admins can export and import snapshots.")));
    }

    private static <T> Result<T> refuse(String code, String key, String fallback) {
        return Result.failure(Error.validation(code, Text.key("controlcore.errors.templates." + key, fallback)));
    }
}
