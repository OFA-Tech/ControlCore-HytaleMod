package net.ofatech.controlcore.application.snapshot;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.automation.AnnouncementService;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.history.HistoryEditor;
import net.ofatech.controlcore.application.history.HistoryModule;
import net.ofatech.controlcore.application.history.HistoryValues;
import net.ofatech.controlcore.application.keymaps.KeymapRegistry;
import net.ofatech.controlcore.application.mods.ModsEditor;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.automation.Announcements;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.keys.CustomKeyBind;
import net.ofatech.controlcore.domain.model.keys.GameActionMode;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.mods.ModsView;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.model.settings.SettingRights;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot.Part;
import net.ofatech.controlcore.domain.model.snapshot.SnapshotsView;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.CustomKeyBindStore;
import net.ofatech.controlcore.domain.ports.config.LayerValues;
import net.ofatech.controlcore.domain.ports.config.SettingPermissionStore;
import net.ofatech.controlcore.domain.ports.config.SnapshotStore;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class SnapshotService {

    static final String UNKNOWN = "Snapshots.Unknown";

    public static final String NODE = "snapshots";
    static final int PREVIEW_LINES = 80;

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final SnapshotStore store;
    private final SettingsRegistry settings;
    private final ServerConfigEditor serverConfig;
    private final KeymapRegistry keymaps;
    private final CustomKeyBindStore customBinds;
    private final SettingPermissionStore permissionStore;
    private final SettingPermissionPolicy policy;
    private final ModsEditor mods;
    private final PlayerData playerData;
    private final Players players;
    private final Permissions permissions;
    private final HistoryEditor history;
    private final Texts texts;
    private final Clock clock;
    private final Log log;
    private final AnnouncementService announcements;

    public SnapshotService(
            SnapshotStore store,
            SettingsRegistry settings,
            ServerConfigEditor serverConfig,
            KeymapRegistry keymaps,
            CustomKeyBindStore customBinds,
            SettingPermissionStore permissionStore,
            SettingPermissionPolicy policy,
            ModsEditor mods,
            PlayerData playerData,
            Players players,
            Permissions permissions,
            HistoryEditor history,
            Texts texts,
            Clock clock,
            Log log,
            AnnouncementService announcements) {
        this.announcements = announcements;
        this.store = store;
        this.settings = settings;
        this.serverConfig = serverConfig;
        this.keymaps = keymaps;
        this.customBinds = customBinds;
        this.permissionStore = permissionStore;
        this.policy = policy;
        this.mods = mods;
        this.playerData = playerData;
        this.players = players;
        this.permissions = permissions;
        this.history = history;
        this.texts = texts;
        this.clock = clock;
        this.log = log;
    }

    record Change(
            String what,
            String current,
            String target,
            Supplier<Result<?>> apply,
            boolean adminOnly,
            Optional<SettingDefinition<?>> setting) {

        Change(String what, String current, String target, Supplier<Result<?>> apply) {
            this(what, current, target, apply, false, Optional.empty());
        }

        Change(String what, String current, String target, Supplier<Result<?>> apply, SettingDefinition<?> setting) {
            this(what, current, target, apply, false, Optional.of(setting));
        }

        Change onlyForAdmins() {
            return new Change(what, current, target, apply, true, setting);
        }
    }

    public record Plan(Snapshot snapshot, List<Change> changes, int skipped, int adminOnly) {

        public Plan(Snapshot snapshot, List<Change> changes, int skipped) {
            this(snapshot, changes, skipped, 0);
        }
    }

    boolean isAdmin(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    private Result<Boolean> mayChange(Snapshot snapshot, Optional<PlayerId> who) {
        if (isAdmin(who) || snapshot.parts().stream().noneMatch(Part::adminOnly)) {
            return Result.success(true);
        }
        return Result.failure(Error.forbidden(
                "Snapshots.AdminParts",
                Text.key(
                                "controlcore.errors.snapshots.admin_parts",
                                "Only admins can delete, replace or (un)mark as profile '{name}': it holds keys, permissions or mods.")
                        .with("name", snapshot.name())));
    }

    private Result<Boolean> mayChangeProfile(Snapshot snapshot, Optional<PlayerId> who) {
        if (snapshot.profile() && !isAdmin(who)) {
            return Result.failure(Error.forbidden(
                    "Snapshots.ProfileReplace",
                    Text.key(
                                    "controlcore.errors.snapshots.profile_replace",
                                    "'{name}' is a profile; only admins can replace, delete or unmark it.")
                            .with("name", snapshot.name())));
        }
        return mayChange(snapshot, who);
    }

    Plan forViewer(Plan plan, Optional<PlayerId> who) {
        if (isAdmin(who)) {
            return plan;
        }
        List<Change> allowed = new ArrayList<>();
        int skipped = plan.skipped();
        int adminOnly = plan.adminOnly();
        for (Change change : plan.changes()) {
            if (change.adminOnly()) {
                adminOnly++;
            } else if (change.setting().isPresent()
                    && policy.rights(who, change.setting().get()) != SettingRights.EDIT) {
                skipped++;
            } else {
                allowed.add(change);
            }
        }
        return new Plan(plan.snapshot(), allowed, skipped, adminOnly);
    }

    public boolean locked(Snapshot snapshot, Optional<PlayerId> who) {
        return mayChange(snapshot, who).isFailure();
    }

    public int keptForAdmins(Optional<PlayerId> who) {
        return (int) store.all().stream()
                .filter(snapshot -> !snapshot.profile() && locked(snapshot, who))
                .count();
    }

    public String deletedText(int deleted, Optional<PlayerId> who, Translator tr) {
        String text = tr.t("controlcore.snapshots.deleted_all", "count", deleted);
        int kept = keptForAdmins(who);
        return kept == 0 ? text : text + " " + tr.t("controlcore.snapshots.kept_for_admins", "count", kept);
    }

    public boolean mayUse(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get()) || permissions.hasOwn(who.get(), NODE);
    }

    public List<Snapshot> all() {
        return store.all();
    }

    public SnapshotsView viewedBy(PlayerId viewer, String name) {
        Translator tr = texts.forPlayer(Optional.of(viewer));
        Optional<PlayerId> who = Optional.of(viewer);
        Actor actor = Actor.player(viewer, name);
        return new SnapshotsView() {
            @Override
            public List<Entry> list() {
                return store.all().stream()
                        .map(snapshot -> new Entry(
                                snapshot.name(),
                                when(snapshot),
                                snapshot.createdBy(),
                                partsText(snapshot, tr),
                                snapshot.profile(),
                                locked(snapshot, who)))
                        .toList();
            }

            @Override
            public List<String> refused() {
                return refusedTexts(tr);
            }

            @Override
            public boolean admin() {
                return isAdmin(who);
            }

            @Override
            public int keptForAdmins() {
                return SnapshotService.this.keptForAdmins(who);
            }

            @Override
            public List<ModChoice> mods() {
                return SnapshotService.this.modChoices(tr);
            }

            @Override
            public Result<String> save(String snapshotName, Set<Part> parts, Set<String> onlyMods) {
                boolean replacing = exists(snapshotName);
                return SnapshotService.this
                        .save(snapshotName, parts, onlyMods, who, actor)
                        .map(saved -> savedText(saved, replacing, tr));
            }

            @Override
            public Result<Preview> preview(String snapshotName) {
                return plan(snapshotName, who, tr).map(plan -> SnapshotService.this.preview(plan, tr));
            }

            @Override
            public Result<String> restore(String snapshotName, boolean snapshotFirst) {
                return SnapshotService.this.restore(snapshotName, snapshotFirst, who, actor, tr);
            }

            @Override
            public Result<String> delete(String snapshotName) {
                return SnapshotService.this
                        .delete(snapshotName, who)
                        .map(deleted -> tr.t("controlcore.snapshots.deleted", "name", deleted));
            }

            @Override
            public Result<String> setProfile(String snapshotName, boolean profile) {
                return SnapshotService.this
                        .setProfile(snapshotName, profile, who)
                        .map(saved -> tr.t(
                                profile ? "controlcore.profiles.marked" : "controlcore.profiles.unmarked",
                                "name",
                                saved.name()));
            }

            @Override
            public Result<String> deleteAll() {
                return SnapshotService.this.deleteAll(who).map(count -> deletedText(count, who, tr));
            }

            @Override
            public Result<String> saveBefore(String base, Set<Part> parts) {
                return SnapshotService.this
                        .saveBefore(base, parts, Set.of(), who, actor)
                        .map(Snapshot::name);
            }
        };
    }

    public Result<Snapshot> setProfile(String rawName, boolean profile, Optional<PlayerId> who) {
        Result<Boolean> allowed = allowed(who);
        if (allowed.isFailure()) {
            return Result.failure(allowed.error());
        }
        return find(rawName)
                .flatMap(snapshot -> mayChangeProfile(snapshot, who).map(ok -> snapshot))
                .flatMap(snapshot -> store.save(snapshot.asProfile(profile)));
    }

    public Result<Integer> deleteAll(Optional<PlayerId> who) {
        Result<Boolean> allowed = allowed(who);
        if (allowed.isFailure()) {
            return Result.failure(allowed.error());
        }
        int deleted = 0;
        for (Snapshot snapshot : store.all()) {
            if (!snapshot.profile() && mayChange(snapshot, who).isSuccess() && store.delete(snapshot.name())) {
                deleted++;
            }
        }
        log.info("Deleted " + deleted + " snapshot(s); profiles were kept");
        return Result.success(deleted);
    }

    public Result<Snapshot> saveBefore(
            String base, Set<Part> parts, Set<String> onlyMods, Optional<PlayerId> who, Actor actor) {
        return save(safetyName(base), allowedParts(parts, who), onlyMods, who, actor);
    }

    public Set<Part> allowedParts(Set<Part> parts, Optional<PlayerId> who) {
        return isAdmin(who)
                ? parts
                : parts.stream().filter(part -> !part.adminOnly()).collect(Collectors.toSet());
    }

    public Result<Snapshot> save(
            String rawName, Set<Part> parts, Set<String> onlyMods, Optional<PlayerId> who, Actor actor) {
        Result<Boolean> allowed = allowed(who);
        if (allowed.isFailure()) {
            return Result.failure(allowed.error());
        }
        if (parts.isEmpty()) {
            return Result.failure(Error.validation(
                    "Snapshots.NoParts",
                    Text.key("controlcore.errors.snapshots.no_parts", "Choose at least one part to save.")));
        }
        if (!isAdmin(who) && parts.stream().anyMatch(Part::adminOnly)) {
            return Result.failure(Error.forbidden(
                    "Snapshots.AdminParts",
                    Text.key(
                            "controlcore.errors.snapshots.admin_parts_save",
                            "Leave out Keys, Permissions and Mods: only admins can save them in a snapshot.")));
        }
        return Snapshot.validName(rawName).flatMap(name -> {
            Optional<Error> refused = refusal(name);
            if (refused.isPresent()) {
                return Result.failure(refused.get());
            }
            Optional<Snapshot> existing = store.find(name);
            if (existing.isPresent()) {
                Result<Boolean> mayReplace = mayChangeProfile(existing.get(), who);
                if (mayReplace.isFailure()) {
                    return Result.failure(mayReplace.error());
                }
            }
            boolean captureLayers =
                    parts.contains(Part.SETTINGS) && policy.mayChangeLayer(who).isSuccess();
            if (captureLayers && settings.layersUnreadable()) {
                return Result.failure(layersUnreadable());
            }
            Snapshot captured = capture(name, parts, onlyMods, actor, captureLayers);
            Snapshot snapshot = existing.map(Snapshot::profile).orElse(false) ? captured.asProfile(true) : captured;
            return store.save(snapshot).map(saved -> {
                log.info(actor.name() + " saved snapshot " + name + " (" + partsList(saved) + ")");
                return saved;
            });
        });
    }

    public Result<Plan> plan(String rawName, Optional<PlayerId> who, Translator tr) {
        Result<Boolean> allowed = allowed(who);
        if (allowed.isFailure()) {
            return Result.failure(allowed.error());
        }
        return find(rawName).map(snapshot -> differences(snapshot, tr, who));
    }

    public SnapshotsView.Preview preview(Plan plan, Translator tr) {
        return preview(plan, tr, PREVIEW_LINES);
    }

    SnapshotsView.Preview preview(Plan plan, Translator tr, int most) {
        List<String> lines = new ArrayList<>();
        for (Change change : plan.changes()) {
            if (lines.size() == most) {
                lines.add(tr.t(
                        "controlcore.snapshots.preview.more",
                        "count",
                        plan.changes().size() - most));
                break;
            }
            lines.add(tr.t(
                            "controlcore.snapshots.preview.line",
                            "what",
                            change.what(),
                            "current",
                            change.current(),
                            "target",
                            change.target())
                    // One change, one line: a command or a value cannot pose as another line.
                    .replaceAll("\\R+", " "));
        }
        return new SnapshotsView.Preview(
                plan.snapshot().name(), lines, plan.changes().size(), plan.skipped(), plan.adminOnly());
    }

    public Result<String> restore(
            String rawName, boolean snapshotFirst, Optional<PlayerId> who, Actor actor, Translator tr) {
        Result<Plan> planned = plan(rawName, who, tr);
        if (planned.isFailure()) {
            return Result.failure(planned.error());
        }
        Plan plan = planned.value();
        return apply(plan, snapshotFirst ? Optional.of(plan.snapshot().name()) : Optional.empty(), who, actor, tr);
    }

    public Result<String> apply(
            Plan plan, Optional<String> saveFirstAs, Optional<PlayerId> who, Actor actor, Translator tr) {
        if (plan.snapshot().settingLayers().isPresent()
                && policy.mayChangeLayer(who).isSuccess()
                && settings.layersUnreadable()) {
            return Result.failure(layersUnreadable());
        }
        String safety = "";
        boolean nothingToBackUp =
                !isAdmin(who) && plan.snapshot().parts().stream().allMatch(Part::adminOnly);
        if (saveFirstAs.isPresent() && !nothingToBackUp) {
            Result<Snapshot> saved = saveBefore(
                    saveFirstAs.get(), plan.snapshot().parts(), plan.snapshot().mods(), who, actor);
            if (saved.isFailure()) {
                return Result.failure(saved.error());
            }
            safety = " "
                    + tr.t(
                            "controlcore.snapshots.safety_saved",
                            "name",
                            saved.value().name());
        }
        Plan allowed = forViewer(plan, who);
        List<String> failures = new ArrayList<>();
        // The log gets codes only: a description can quote a value saved in the snapshot.
        List<String> logged = new ArrayList<>();
        int applied = ChangeContext.restoringSnapshot(actor, () -> {
            int[] done = {0};
            // Settings go back in any order: a switch that is off now, or a rule between two settings, never makes
            // a step fail; a rule a mod put on a setting judges the values the restore ends with.
            List<SettingsRegistry.Refusal> refused = settings.restoring(() -> {
                for (Change change : allowed.changes()) {
                    Result<?> result;
                    try {
                        result = change.apply().get();
                    } catch (RuntimeException e) {
                        result = Result.failure(Error.failure("Snapshots.ApplyFailed", String.valueOf(e.getMessage())));
                    }
                    if (result.isSuccess()) {
                        done[0]++;
                    } else {
                        failures.add(change.what() + ": " + tr.error(result.error()));
                        logged.add(change.what() + " failed (" + result.error().code() + ")");
                    }
                }
            });
            for (SettingsRegistry.Refusal refusal : refused) {
                String what = refusal.player().isPresent()
                                || settings.definition(refusal.id())
                                        .filter(SettingDefinition::isLayered)
                                        .isPresent()
                        ? refusal.id().toString()
                        : history.what(Kind.SETTING, refusal.id().toString(), tr);
                done[0]--;
                failures.add(what + ": " + tr.error(refusal.error()));
                logged.add(what + " failed (" + refusal.error().code() + ")");
            }
            return done[0];
        });
        playerData.flush();
        log.info(actor.name() + " restored snapshot " + plan.snapshot().name() + ": " + applied + " change(s), "
                + failures.size() + " failed");
        logged.forEach(failure -> log.warn("Snapshot " + plan.snapshot().name() + ": " + failure));
        String text = tr.t(
                "controlcore.snapshots.restored",
                "name",
                plan.snapshot().name(),
                "applied",
                applied,
                "failed",
                failures.size());
        if (!failures.isEmpty()) {
            text += " " + tr.t("controlcore.snapshots.first_failure", "failure", failures.getFirst());
        }
        if (allowed.adminOnly() > 0) {
            text += " " + tr.t("controlcore.snapshots.preview.admin_only", "count", allowed.adminOnly());
        }
        return Result.success(text + safety);
    }

    public Result<String> delete(String rawName, Optional<PlayerId> who) {
        Result<Boolean> allowed = allowed(who);
        if (allowed.isFailure()) {
            return Result.failure(allowed.error());
        }
        return find(rawName)
                .flatMap(snapshot -> mayChangeProfile(snapshot, who).map(ok -> snapshot))
                .map(snapshot -> {
                    store.delete(snapshot.name());
                    log.info("Deleted snapshot " + snapshot.name());
                    return snapshot.name();
                });
    }

    public String when(Snapshot snapshot) {
        return WHEN.format(snapshot.createdAt().atZone(ZoneId.systemDefault()));
    }

    public String partsText(Snapshot snapshot, Translator tr) {
        List<String> names = new ArrayList<>();
        for (Part part : snapshot.parts()) {
            String name = tr.t("controlcore.snapshots.part." + part.id());
            if (part == Part.SETTINGS && !snapshot.mods().isEmpty()) {
                name += " (" + String.join(", ", new TreeSet<>(snapshot.mods())) + ")";
            }
            names.add(name);
        }
        return String.join(", ", names);
    }

    public boolean exists(String rawName) {
        return Snapshot.validName(rawName)
                .map(name -> store.find(name).isPresent())
                .orElse(false);
    }

    public String savedText(Snapshot snapshot, boolean replaced, Translator tr) {
        if (!replaced) {
            return savedText(snapshot, tr);
        }
        String text = tr.t("controlcore.snapshots.replaced", "name", snapshot.name(), "parts", partsText(snapshot, tr));
        return snapshot.profile() ? text + " " + tr.t("controlcore.snapshots.still_profile") : text;
    }

    public String savedText(Snapshot snapshot, Translator tr) {
        return tr.t("controlcore.snapshots.saved", "name", snapshot.name(), "parts", partsText(snapshot, tr));
    }

    public List<SnapshotsView.ModChoice> modChoices(Translator tr) {
        Map<String, String> found = new TreeMap<>();
        for (SettingDefinition<?> definition : settings.definitions()) {
            if (definition.scope() == SettingScope.SERVER || definition.isLayered()) {
                String namespace = definition.id().namespace();
                found.putIfAbsent(namespace, tr.translate(settings.modName(namespace)));
            }
        }
        return found.entrySet().stream()
                .map(entry -> new SnapshotsView.ModChoice(entry.getKey(), entry.getValue()))
                .toList();
    }

    /** The files that are there but not loaded, one text each in the reader's language. */
    public List<String> refusedTexts(Translator tr) {
        return store.refused().stream()
                .map(refused -> tr.translate(refused.text()))
                .toList();
    }

    private Optional<Error> refusal(String name) {
        return store.refused(name).map(refused -> Error.conflict(refused.code(), refused.text()));
    }

    Result<Snapshot> find(String rawName) {
        return Snapshot.validName(rawName)
                .flatMap(name -> store.find(name)
                        .<Result<Snapshot>>map(Result::success)
                        .orElseGet(() -> refusal(name)
                                .<Result<Snapshot>>map(Result::failure)
                                .orElseGet(() -> Result.failure(Error.notFound(
                                        UNKNOWN,
                                        Text.key("controlcore.errors.snapshots.unknown", "There is no snapshot {name}.")
                                                .with("name", name))))));
    }

    public Plan defaultsPlan(Snapshot label, Translator tr) {
        List<Change> changes = new ArrayList<>();
        int skipped = 0;
        if (label.has(Part.CONFIG) || label.has(Part.WORLDS)) {
            for (SettingSnapshot current : serverConfig.snapshot(SettingScope.SERVER, Optional.empty())) {
                Part part = ServerConfigEditor.isWorld(current.id()) ? Part.WORLDS : Part.CONFIG;
                if (!label.has(part) || current.access() == SettingAccess.READ_ONLY || !current.overridden()) {
                    continue;
                }
                if (!serverConfig.hasDefault(current.id())) {
                    skipped++;
                    continue;
                }
                String id = current.id().toString();
                changes.add(new Change(
                        history.what(Kind.SERVER_CONFIG, id, tr),
                        shown(current.value(), tr),
                        tr.t(
                                "controlcore.snapshots.value.default",
                                "value",
                                current.definition().formattedDefault()),
                        () -> serverConfig.reset(current.id(), Optional.empty()),
                        current.definition()));
            }
        }
        if (label.has(Part.SETTINGS)) {
            for (SettingSnapshot current : settings.snapshot(SettingScope.SERVER, Optional.empty())) {
                if (!current.overridden()) {
                    continue;
                }
                String id = current.id().toString();
                changes.add(new Change(
                        history.what(Kind.SETTING, id, tr),
                        shown(current.value(), tr),
                        tr.t(
                                "controlcore.snapshots.value.default",
                                "value",
                                current.definition().formattedDefault()),
                        () -> settings.reset(current.id(), Optional.empty()),
                        current.definition()));
            }
            settings.storedLayers()
                    .forEach((id, values) -> settings.definition(id)
                            .filter(SettingDefinition::isLayered)
                            .ifPresent(definition -> layerChanges(definition, values, LayerValues.EMPTY, tr, changes)));
        }
        return new Plan(label, changes, skipped);
    }

    private Result<Boolean> allowed(Optional<PlayerId> who) {
        if (mayUse(who)) {
            return Result.success(true);
        }
        return Result.failure(Error.forbidden(
                "Snapshots.Forbidden",
                Text.key("controlcore.errors.snapshots.forbidden", "Only admins can use snapshots.")));
    }

    private String safetyName(String name) {
        String base = "before-" + name;
        base = base.length() > 33 ? base.substring(0, 33) : base;
        String candidate = base;
        for (int number = 2; store.find(candidate).isPresent(); number++) {
            candidate = base + "-" + number;
        }
        return candidate;
    }

    private static String partsList(Snapshot snapshot) {
        return snapshot.parts().stream().map(Part::id).collect(Collectors.joining(", "));
    }

    private static Error layersUnreadable() {
        return Error.failure(
                "Snapshots.LayersUnreadable",
                Text.key(
                        "controlcore.errors.snapshots.layers_unreadable",
                        "SettingLayers.json could not be read. No changes were made."));
    }

    private Snapshot capture(String name, Set<Part> parts, Set<String> onlyMods, Actor actor, boolean captureLayers) {
        Map<String, String> config = new TreeMap<>();
        Map<String, String> settingValues = new TreeMap<>();
        Map<String, LayerValues> layerValues = new TreeMap<>();
        Set<String> namespaces = new TreeSet<>();
        Map<String, String> serverKeys = new TreeMap<>();
        List<CustomKeyBind> binds = new ArrayList<>();
        Map<String, SettingPermission> rules = new TreeMap<>();
        Map<String, Boolean> enabled = new TreeMap<>();
        Map<String, Map<String, String>> playerValues = new TreeMap<>();
        // Rules nobody could read are not "no rules": restoring that would remove every one of them.
        if (parts.contains(Part.PERMISSIONS) && permissionStore.unreadable()) {
            parts = parts.stream().filter(part -> part != Part.PERMISSIONS).collect(Collectors.toSet());
        }
        if (parts.contains(Part.CONFIG) || parts.contains(Part.WORLDS)) {
            for (SettingSnapshot snapshot : serverConfig.snapshot(SettingScope.SERVER, Optional.empty())) {
                Part part = ServerConfigEditor.isWorld(snapshot.id()) ? Part.WORLDS : Part.CONFIG;
                if (parts.contains(part) && snapshot.access() != SettingAccess.READ_ONLY) {
                    config.put(snapshot.id().toString(), snapshot.value());
                }
            }
        }
        if (parts.contains(Part.SETTINGS)) {
            Set<String> wanted = lower(onlyMods);
            for (SettingSnapshot snapshot : settings.snapshot(SettingScope.SERVER, Optional.empty())) {
                String namespace = snapshot.id().namespace();
                if (!wanted.isEmpty() && !wanted.contains(namespace)) {
                    continue;
                }
                namespaces.add(namespace);
                if (snapshot.overridden()) {
                    settingValues.put(snapshot.id().toString(), snapshot.value());
                }
            }
            if (captureLayers) {
                Map<SettingId, LayerValues> stored = settings.storedLayers();
                for (SettingDefinition<?> definition : settings.definitions()) {
                    SettingId id = definition.id();
                    if (definition.isLayered() && (wanted.isEmpty() || wanted.contains(id.namespace()))) {
                        namespaces.add(id.namespace());
                        LayerValues values = stored.get(id);
                        if (values != null) {
                            layerValues.put(id.toString(), values);
                        }
                    }
                }
            }
        }
        Map<String, String> gameActionModes = new TreeMap<>();
        if (parts.contains(Part.KEYS)) {
            for (KeyAction action : keymaps.actions()) {
                if (keymaps.hasServerKeys(action.id())) {
                    serverKeys.put(
                            action.id().toString(),
                            keymaps.serverKeys(action.id()).toString());
                }
            }
            binds.addAll(customBinds.all());
            for (KeyAction action : keymaps.actions()) {
                GameActionMode mode = keymaps.gameAction(action.id());
                if (mode != GameActionMode.SERVER_SETTING) {
                    gameActionModes.put(action.id().toString(), mode.id());
                }
            }
        }
        if (parts.contains(Part.PERMISSIONS)) {
            permissionStore.all().forEach((target, rule) -> {
                if (!rule.isInherit()) {
                    rules.put(target, rule);
                }
            });
        }
        if (parts.contains(Part.MODS)) {
            for (ModsView.Entry entry : mods.viewedBy(Optional.empty()).list()) {
                if (entry.manageable()) {
                    enabled.put(entry.mod().id(), entry.mod().enabledAfterRestart());
                }
            }
        }
        if (parts.contains(Part.PLAYERS)) {
            playerData.all().forEach((player, values) -> {
                Map<String, String> kept = new TreeMap<>();
                values.forEach((key, value) -> {
                    if (playerKey(key)) {
                        kept.put(key, value);
                    }
                });
                if (!kept.isEmpty()) {
                    playerValues.put(player.value().toString(), kept);
                }
            });
        }
        return new Snapshot(
                name,
                clock.now(),
                actor.isMod() ? "" : actor.name(),
                parts.isEmpty() ? EnumSet.noneOf(Part.class) : EnumSet.copyOf(parts),
                parts.contains(Part.SETTINGS) ? namespaces : Set.of(),
                config,
                settingValues,
                serverKeys,
                binds,
                parts.contains(Part.KEYS) ? Optional.of(gameActionModes) : Optional.empty(),
                rules,
                enabled,
                playerValues,
                parts.contains(Part.ANNOUNCEMENTS) ? Optional.of(announcements.state()) : Optional.empty(),
                false,
                false,
                captureLayers ? Optional.of(layerValues) : Optional.empty());
    }

    Plan differences(Snapshot snapshot, Translator tr, Optional<PlayerId> who) {
        return forViewer(differences(snapshot, tr), who);
    }

    private Plan differences(Snapshot snapshot, Translator tr) {
        List<Change> changes = new ArrayList<>();
        List<Change> adminOnly = new ArrayList<>();
        int[] skipped = {0};
        if (snapshot.has(Part.CONFIG) || snapshot.has(Part.WORLDS)) {
            snapshot.config().forEach((id, value) -> {
                boolean world =
                        SettingId.parse(id).map(ServerConfigEditor::isWorld).orElse(false);
                if (!snapshot.has(world ? Part.WORLDS : Part.CONFIG)) {
                    return;
                }
                Result<SettingSnapshot> current =
                        SettingId.parse(id).flatMap(parsed -> serverConfig.read(parsed, Optional.empty()));
                if (current.isFailure() || current.value().access() == SettingAccess.READ_ONLY) {
                    skipped[0]++;
                } else if (!current.value().value().equals(value)) {
                    SettingId parsed = current.value().id();
                    changes.add(new Change(
                            history.what(Kind.SERVER_CONFIG, id, tr),
                            shown(current.value().value(), tr),
                            shown(value, tr),
                            () -> serverConfig.write(parsed, Optional.empty(), value),
                            current.value().definition()));
                }
            });
        }
        if (snapshot.has(Part.SETTINGS) && snapshot.partial()) {
            snapshot.settings().forEach((id, target) -> {
                Result<SettingSnapshot> current =
                        SettingId.parse(id).flatMap(parsed -> settings.read(parsed, Optional.empty()));
                if (current.isFailure()) {
                    skipped[0]++;
                } else if (!current.value().value().equals(target)) {
                    SettingId parsed = current.value().id();
                    changes.add(new Change(
                            history.what(Kind.SETTING, id, tr),
                            shown(current.value().value(), tr),
                            shown(target, tr),
                            () -> settings.write(parsed, Optional.empty(), target),
                            current.value().definition()));
                }
            });
        } else if (snapshot.has(Part.SETTINGS)) {
            Set<String> known = new LinkedHashSet<>();
            for (SettingSnapshot current : settings.snapshot(SettingScope.SERVER, Optional.empty())) {
                String id = current.id().toString();
                if (!snapshot.mods().contains(current.id().namespace())) {
                    continue;
                }
                known.add(id);
                String target = snapshot.settings().get(id);
                // An import never carries these, so "missing" does not mean "back to the default".
                if (snapshot.imported() && TemplateService.secret(id)) {
                    continue;
                }
                if (target != null && !target.equals(current.value())) {
                    changes.add(new Change(
                            history.what(Kind.SETTING, id, tr),
                            shown(current.value(), tr),
                            shown(target, tr),
                            () -> settings.write(current.id(), Optional.empty(), target),
                            current.definition()));
                } else if (target == null && current.overridden()) {
                    changes.add(new Change(
                            history.what(Kind.SETTING, id, tr),
                            shown(current.value(), tr),
                            tr.t(
                                    "controlcore.snapshots.value.default",
                                    "value",
                                    current.definition().formattedDefault()),
                            () -> settings.reset(current.id(), Optional.empty()),
                            current.definition()));
                }
            }
            skipped[0] += (int) snapshot.settings().keySet().stream()
                    .filter(id -> !known.contains(id))
                    .count();
        }
        if (snapshot.has(Part.SETTINGS)) {
            snapshot.settingLayers().ifPresent(wanted -> {
                Map<SettingId, LayerValues> current = settings.storedLayers();
                Set<String> known = new HashSet<>();
                for (SettingDefinition<?> definition : settings.definitions()) {
                    SettingId id = definition.id();
                    if (!definition.isLayered()
                            || !snapshot.mods().contains(id.namespace())
                            || snapshot.imported() && TemplateService.secret(id.toString())) {
                        continue;
                    }
                    known.add(id.toString());
                    layerChanges(
                            definition,
                            current.getOrDefault(id, LayerValues.EMPTY),
                            wanted.getOrDefault(id.toString(), LayerValues.EMPTY),
                            tr,
                            changes);
                }
                wanted.forEach((id, values) -> {
                    if (!known.contains(id)) {
                        skipped[0] += values.world().size() + (values.server().isPresent() ? 1 : 0);
                    }
                });
            });
        }
        if (snapshot.has(Part.KEYS)) {
            keyChanges(snapshot, tr, adminOnly);
        }
        if (snapshot.has(Part.PERMISSIONS)) {
            Map<String, SettingPermission> current = permissionStore.all();
            Set<String> targets = new TreeSet<>(snapshot.permissions().keySet());
            current.forEach((target, rule) -> {
                if (!rule.isInherit()) {
                    targets.add(target);
                }
            });
            for (String target : targets) {
                SettingPermission now = current.getOrDefault(target, SettingPermission.INHERIT);
                SettingPermission then = snapshot.permissions().getOrDefault(target, SettingPermission.INHERIT);
                if (!now.equals(then)) {
                    adminOnly.add(new Change(
                            history.what(Kind.PERMISSION, target, tr),
                            history.shown(Kind.PERMISSION, HistoryValues.rule(now), tr),
                            history.shown(Kind.PERMISSION, HistoryValues.rule(then), tr),
                            () -> policy.replaceRule(
                                    target, then.view().orElse(""), then.edit().orElse(""))));
                }
            }
        }
        if (snapshot.has(Part.MODS)) {
            ModsView view = mods.viewedBy(Optional.empty());
            Map<String, ModsView.Entry> entries = new HashMap<>();
            view.list().forEach(entry -> entries.put(entry.mod().id(), entry));
            snapshot.modsEnabled().forEach((id, wanted) -> {
                ModsView.Entry entry = entries.get(id);
                if (entry == null || !entry.manageable()) {
                    skipped[0]++;
                } else if (entry.mod().enabledAfterRestart() != wanted) {
                    adminOnly.add(new Change(
                            entry.mod().name(),
                            history.shown(Kind.MOD, Boolean.toString(!wanted), tr),
                            history.shown(Kind.MOD, Boolean.toString(wanted), tr),
                            () -> view.setEnabled(id, wanted)));
                }
            });
        }
        if (snapshot.has(Part.PLAYERS)) {
            playerChanges(snapshot, tr, adminOnly, skipped);
        }
        if (snapshot.has(Part.ANNOUNCEMENTS) && snapshot.announcements().isPresent()) {
            Announcements wanted = snapshot.announcements().get();
            Announcements now = announcements.state();
            if (!now.equals(wanted)) {
                adminOnly.add(new Change(
                        tr.t("controlcore.snapshots.part.announcements"),
                        announcements.summary(now, tr),
                        announcements.summary(wanted, tr),
                        () -> announcements.restore(wanted, Optional.empty())));
            }
        }
        adminOnly.forEach(change -> changes.add(change.onlyForAdmins()));
        return new Plan(snapshot, changes, skipped[0]);
    }

    private void layerChanges(
            SettingDefinition<?> definition,
            LayerValues current,
            LayerValues wanted,
            Translator tr,
            List<Change> changes) {
        SettingId id = definition.id();
        if (!current.server().equals(wanted.server())) {
            changes.add(layerChange(
                    id,
                    SettingLayer.SERVER,
                    Optional.empty(),
                    current.server(),
                    wanted.server(),
                    tr,
                    () -> wanted.server().isPresent()
                            ? settings.writeServerDefault(id, wanted.server().get())
                            : settings.resetServerDefault(id)));
        }
        Set<String> worlds = new TreeSet<>(current.world().keySet());
        worlds.addAll(wanted.world().keySet());
        for (String world : worlds) {
            Optional<String> now = Optional.ofNullable(current.world().get(world));
            Optional<String> then = Optional.ofNullable(wanted.world().get(world));
            if (!now.equals(then)) {
                changes.add(layerChange(
                        id,
                        SettingLayer.WORLD,
                        Optional.of(world),
                        now,
                        then,
                        tr,
                        () -> then.isPresent()
                                ? settings.writeWorld(id, world, then.get())
                                : settings.resetWorld(id, world)));
            }
        }
    }

    private Change layerChange(
            SettingId id,
            SettingLayer layer,
            Optional<String> world,
            Optional<String> current,
            Optional<String> wanted,
            Translator tr,
            Supplier<Result<?>> apply) {
        String target = HistoryModule.encodeLayerTarget(id, layer, world);
        String notSet = tr.t("controlcore.panel.layer.not_set");
        return new Change(
                        history.what(Kind.LAYER, target, tr),
                        current.map(value -> shown(value, tr)).orElse(notSet),
                        wanted.map(value -> shown(value, tr)).orElse(notSet),
                        apply)
                .onlyForAdmins();
    }

    private void keyChanges(Snapshot snapshot, Translator tr, List<Change> changes) {
        Map<String, CustomKeyBind> wanted = new LinkedHashMap<>();
        snapshot.customBinds().forEach(bind -> wanted.put(bind.name(), bind));
        Map<String, CustomKeyBind> current = new LinkedHashMap<>();
        customBinds.all().forEach(bind -> current.put(bind.name(), bind));
        Set<String> serverRun = new HashSet<>();
        if (snapshot.imported()) {
            // A file never carries keys that run as the server, so this server's own stay as they are now.
            customBinds.all().stream().filter(CustomKeyBind::runAsServer).forEach(local -> {
                serverRun.add(KeymapRegistry.CUSTOM + ":" + local.name());
                wanted.remove(local.name());
                current.remove(local.name());
            });
        }
        for (CustomKeyBind bind : wanted.values()) {
            CustomKeyBind now = current.get(bind.name());
            if (!bind.equals(now)) {
                changes.add(new Change(
                        history.what(Kind.CUSTOM_BIND, KeymapRegistry.CUSTOM + ":" + bind.name(), tr),
                        history.shown(Kind.CUSTOM_BIND, HistoryValues.bind(Optional.ofNullable(now)), tr),
                        history.shown(Kind.CUSTOM_BIND, HistoryValues.bind(Optional.of(bind)), tr),
                        () -> keymaps.addCustom(bind.name(), bind.keys(), bind.command(), bind.runAsServer())));
            }
        }
        for (CustomKeyBind bind : current.values()) {
            if (!wanted.containsKey(bind.name())) {
                changes.add(new Change(
                        history.what(Kind.CUSTOM_BIND, KeymapRegistry.CUSTOM + ":" + bind.name(), tr),
                        history.shown(Kind.CUSTOM_BIND, HistoryValues.bind(Optional.of(bind)), tr),
                        history.shown(Kind.CUSTOM_BIND, "", tr),
                        () -> keymaps.removeCustom(bind.name())));
            }
        }
        Set<SettingId> ids = new LinkedHashSet<>();
        for (KeyAction action : keymaps.actions()) {
            boolean custom = KeymapRegistry.CUSTOM.equals(action.id().namespace());
            if (!custom || wanted.containsKey(action.id().key())) {
                ids.add(action.id());
            }
        }
        wanted.keySet().forEach(name -> ids.add(new SettingId(KeymapRegistry.CUSTOM, name)));
        for (SettingId id : ids) {
            String target = snapshot.serverKeys().get(id.toString());
            String now = keymaps.find(id).isPresent() && keymaps.hasServerKeys(id)
                    ? keymaps.serverKeys(id).toString()
                    : null;
            if (Objects.equals(target, now)) {
                continue;
            }
            String what = history.what(Kind.SERVER_KEYS, id.toString(), tr);
            String nowText = now == null ? tr.t("controlcore.snapshots.value.default_keys") : now;
            if (target != null) {
                changes.add(new Change(what, nowText, target, () -> keymaps.bindServer(id, target)));
            } else if (keymaps.find(id).isPresent()) {
                changes.add(new Change(
                        what,
                        nowText,
                        tr.t("controlcore.snapshots.value.default_keys"),
                        () -> keymaps.resetServerBind(id)));
            }
        }
        snapshot.gameActions().ifPresent(modes -> {
            for (KeyAction action : keymaps.actions()) {
                if (snapshot.imported() && serverRun.contains(action.id().toString())) {
                    continue;
                }
                GameActionMode now = keymaps.gameAction(action.id());
                GameActionMode then =
                        GameActionMode.parse(modes.get(action.id().toString())).orElse(GameActionMode.SERVER_SETTING);
                if (now != then) {
                    changes.add(new Change(
                            history.what(Kind.GAME_ACTION, action.id().toString(), tr),
                            history.shown(Kind.GAME_ACTION, now.id(), tr),
                            history.shown(Kind.GAME_ACTION, then.id(), tr),
                            () -> keymaps.setGameAction(action.id(), then)));
                }
            }
        });
    }

    private void playerChanges(Snapshot snapshot, Translator tr, List<Change> changes, int[] skipped) {
        Map<PlayerId, Map<String, String>> stored = playerData.all();
        Map<String, Map<String, String>> wanted = new TreeMap<>(snapshot.players());
        stored.forEach((player, values) -> {
            if (values.keySet().stream().anyMatch(SnapshotService::playerKey)) {
                wanted.putIfAbsent(player.value().toString(), Map.of());
            }
        });
        wanted.forEach((uuid, values) -> {
            PlayerId player;
            try {
                player = PlayerId.of(UUID.fromString(uuid));
            } catch (IllegalArgumentException e) {
                skipped[0]++;
                return;
            }
            String playerName = players.find(player).map(info -> info.name()).orElse(uuid.substring(0, 8));
            Map<String, String> now = stored.getOrDefault(player, Map.of());
            Set<String> keys = new TreeSet<>(values.keySet());
            now.keySet().stream().filter(SnapshotService::playerKey).forEach(keys::add);
            for (String key : keys) {
                String then = values.get(key);
                String current = now.get(key);
                if (Objects.equals(then, current)) {
                    continue;
                }
                Optional<Change> change = playerChange(player, playerName, key, current, then, tr);
                if (change.isPresent()) {
                    changes.add(change.get());
                } else {
                    skipped[0]++;
                }
            }
        });
    }

    private Optional<Change> playerChange(
            PlayerId player, String playerName, String key, String current, String then, Translator tr) {
        String defaultText = tr.t("controlcore.snapshots.value.player_default");
        if (key.startsWith(SettingsRegistry.PLAYER_KEY_PREFIX)) {
            Result<SettingId> id = SettingId.parse(key.substring(SettingsRegistry.PLAYER_KEY_PREFIX.length()));
            if (id.isFailure() || settings.definition(id.value()).isEmpty()) {
                return Optional.empty();
            }
            SettingId setting = id.value();
            String name = tr.translate(settings.definition(setting).get().nameText());
            return Optional.of(new Change(
                    tr.t("controlcore.snapshots.what.player", "player", playerName, "name", name),
                    current == null ? defaultText : shown(current, tr),
                    then == null ? defaultText : shown(then, tr),
                    () -> then == null
                            ? settings.reset(setting, Optional.of(player))
                            : settings.write(setting, Optional.of(player), then)));
        }
        if (key.startsWith(KeymapRegistry.PLAYER_KEY_PREFIX)) {
            Result<SettingId> id = SettingId.parse(key.substring(KeymapRegistry.PLAYER_KEY_PREFIX.length()));
            if (id.isFailure() || keymaps.find(id.value()).isEmpty()) {
                return Optional.empty();
            }
            SettingId action = id.value();
            String name = tr.translate(keymaps.find(action).get().nameText());
            return Optional.of(new Change(
                    tr.t("controlcore.snapshots.what.player", "player", playerName, "name", name),
                    current == null ? defaultText : current,
                    then == null ? defaultText : then,
                    () -> then == null ? keymaps.resetBind(action, player) : keymaps.bind(action, player, then)));
        }
        return Optional.empty();
    }

    private static boolean playerKey(String key) {
        return key.startsWith(SettingsRegistry.PLAYER_KEY_PREFIX) || key.startsWith(KeymapRegistry.PLAYER_KEY_PREFIX);
    }

    private static String shown(String value, Translator tr) {
        return value == null || value.isEmpty() ? tr.t("controlcore.history.value.empty") : value;
    }

    private static Set<String> lower(Set<String> values) {
        return values.stream()
                .map(value -> value.strip().toLowerCase(java.util.Locale.ROOT))
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toSet());
    }
}
