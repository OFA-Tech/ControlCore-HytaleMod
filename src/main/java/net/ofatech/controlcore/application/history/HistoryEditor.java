package net.ofatech.controlcore.application.history;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.application.aliases.AliasService;
import net.ofatech.controlcore.application.automation.AnnouncementService;
import net.ofatech.controlcore.application.backups.BackupService;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.claims.ClaimService;
import net.ofatech.controlcore.application.frequencies.FrequencyService;
import net.ofatech.controlcore.application.hub.ShortcutService;
import net.ofatech.controlcore.application.keymaps.KeymapRegistry;
import net.ofatech.controlcore.application.maintenance.MaintenanceService;
import net.ofatech.controlcore.application.mods.ModsEditor;
import net.ofatech.controlcore.application.players.PlayerHistory;
import net.ofatech.controlcore.application.saves.SaveAdmin;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.application.world.SpawnService;
import net.ofatech.controlcore.application.world.WarpService;
import net.ofatech.controlcore.application.world.WeatherService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.history.HistoryView;
import net.ofatech.controlcore.domain.model.history.ModEntry;
import net.ofatech.controlcore.domain.model.keys.GameActionMode;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;
import net.ofatech.controlcore.domain.model.settings.SettingRights;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.text.Names;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.ports.game.Warps;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class HistoryEditor {

    public static final String VIEW = "history";
    public static final String ROLLBACK = "history.rollback";

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ChangeHistory history;
    private final SettingsRegistry settings;
    private final ServerConfigEditor serverConfig;
    private final KeymapRegistry keymaps;
    private final SettingPermissionPolicy policy;
    private final ModsEditor mods;
    private final Permissions permissions;
    private final Texts texts;
    private final BansService bans;
    private final PlayerHistory players;
    private final Clock clock;
    private final MaintenanceService maintenance;
    private final AnnouncementService announcements;
    private final BackupService backups;
    private final ShortcutService shortcuts;
    private final AliasService aliases;
    private final ClaimService claims;
    private final FrequencyService frequencies;
    private volatile java.time.Duration syncWait = java.time.Duration.ofSeconds(30);

    private final ModCatalog catalog;
    private final WarpService warps;
    private final SpawnService spawn;
    private final WeatherService weather;
    private final Set<Long> undoing = ConcurrentHashMap.newKeySet();

    public HistoryEditor(
            ChangeHistory history,
            SettingsRegistry settings,
            ServerConfigEditor serverConfig,
            KeymapRegistry keymaps,
            SettingPermissionPolicy policy,
            ModsEditor mods,
            Permissions permissions,
            Texts texts,
            BansService bans,
            PlayerHistory players,
            Clock clock,
            MaintenanceService maintenance,
            AnnouncementService announcements,
            BackupService backups,
            ShortcutService shortcuts,
            AliasService aliases,
            ClaimService claims,
            FrequencyService frequencies,
            ModCatalog catalog,
            WarpService warps,
            SpawnService spawn,
            WeatherService weather) {
        this.weather = weather;
        this.spawn = spawn;
        this.warps = warps;
        this.catalog = catalog;
        this.claims = claims;
        this.frequencies = frequencies;
        this.shortcuts = shortcuts;
        this.aliases = aliases;
        this.history = history;
        this.settings = settings;
        this.serverConfig = serverConfig;
        this.keymaps = keymaps;
        this.policy = policy;
        this.mods = mods;
        this.permissions = permissions;
        this.texts = texts;
        this.bans = bans;
        this.players = players;
        this.clock = clock;
        this.maintenance = maintenance;
        this.announcements = announcements;
        this.backups = backups;
    }

    public boolean maySee(Optional<PlayerId> viewer) {
        return viewer.isEmpty() || policy.isAdmin(viewer.get()) || permissions.hasOwn(viewer.get(), VIEW);
    }

    public boolean mayRollBack(Optional<PlayerId> viewer) {
        return viewer.isEmpty() || policy.isAdmin(viewer.get()) || permissions.hasOwn(viewer.get(), ROLLBACK);
    }

    public HistoryView viewedBy(PlayerId viewer, String name) {
        Translator tr = texts.forPlayer(Optional.of(viewer));
        Optional<PlayerId> who = Optional.of(viewer);
        return new HistoryView() {
            @Override
            public List<Entry> entries() {
                return maySee(who) ? HistoryEditor.this.entries(history.newestFirst(), tr, who) : List.of();
            }

            @Override
            public List<Entry> entries(int newest) {
                if (!maySee(who)) {
                    return List.of();
                }
                List<ChangeRecord> records = visible(history.newestFirst(), who);
                return HistoryEditor.this.entries(records.subList(0, Math.min(newest, records.size())), tr, who);
            }

            @Override
            public int total() {
                if (!maySee(who)) {
                    return 0;
                }
                return everything(who)
                        ? history.size()
                        : visible(history.newestFirst(), who).size();
            }

            @Override
            public long newest() {
                return history.newestId();
            }

            @Override
            public Set<String> targets() {
                if (!maySee(who)) {
                    return Set.of();
                }
                if (everything(who)) {
                    return history.targets();
                }
                return visible(history.newestFirst(), who).stream()
                        .map(ChangeRecord::target)
                        .collect(Collectors.toSet());
            }

            @Override
            public boolean canRollback() {
                return mayRollBack(who);
            }

            @Override
            public Result<String> rollback(long id) {
                return HistoryEditor.this.rollback(id, who, Actor.player(viewer, name), tr);
            }

            @Override
            public CompletableFuture<Result<String>> rollbackLater(long id) {
                return HistoryEditor.this.rollbackLater(id, who, Actor.player(viewer, name), tr);
            }

            @Override
            public boolean canClear() {
                return mayClear(who);
            }

            @Override
            public Result<String> clear(Optional<Duration> olderThan) {
                return HistoryEditor.this.clear(olderThan, who, tr);
            }
        };
    }

    public boolean mayClear(Optional<PlayerId> viewer) {
        return viewer.isEmpty() || policy.isAdmin(viewer.get());
    }

    public Result<String> clear(Optional<Duration> olderThan, Optional<PlayerId> who, Translator tr) {
        if (!mayClear(who)) {
            return Result.failure(Error.forbidden(
                    "History.ClearForbidden",
                    Text.key("controlcore.errors.history.clear_forbidden", "Only admins can clear the history.")));
        }
        Instant before = olderThan.map(age -> clock.now().minus(age)).orElse(Instant.MAX);
        ChangeLogStore.Removed removed = history.clearBefore(before);
        String said = olderThan
                .map(age -> tr.t("controlcore.history.cleared_older", "count", removed.all(), "days", age.toDays()))
                .orElseGet(() -> tr.t("controlcore.history.cleared_all", "count", removed.all()));
        return Result.success(
                removed.ofMods() == 0
                        ? said
                        : said + " " + tr.t("controlcore.history.cleared_mods", "mods", removed.ofMods()));
    }

    public record Listed(ChangeRecord record, HistoryView.Entry entry) {}

    public List<HistoryView.Entry> entries(Translator tr, Optional<PlayerId> viewer) {
        return entries(history.newestFirst(), tr, viewer);
    }

    public List<Listed> listed(Translator tr, Optional<PlayerId> viewer) {
        return listed(history.newestFirst(), tr, viewer);
    }

    private List<HistoryView.Entry> entries(List<ChangeRecord> records, Translator tr, Optional<PlayerId> viewer) {
        return listed(records, tr, viewer).stream().map(Listed::entry).toList();
    }

    private List<Listed> listed(List<ChangeRecord> records, Translator tr, Optional<PlayerId> viewer) {
        Set<Long> rolledBack = history.rolledBackIds();
        boolean mayRollBack = mayRollBack(viewer);
        boolean mayUndoMods = mayRollBack && everything(viewer);
        List<ChangeRecord> shown = visible(records, viewer);
        Map<String, String> modNames =
                shown.stream().anyMatch(record -> record.kind() == Kind.MOD) ? modNames(viewer) : Map.of();
        // Every mod's name: whoever may not see a mod has lost its entries in visible() already.
        Map<String, String> recorders =
                shown.stream().anyMatch(record -> record.mod().isPresent()) ? modNames(Optional.empty()) : Map.of();
        return shown.stream()
                .map(record -> new Listed(
                        record,
                        entry(
                                record,
                                tr,
                                rolledBack.contains(record.id()),
                                record.mod()
                                        .map(mod -> mayUndoMods && mod.undo().isPresent())
                                        .orElse(mayRollBack),
                                modNames,
                                recorders)))
                .toList();
    }

    private boolean everything(Optional<PlayerId> viewer) {
        return viewer.isEmpty() || policy.isAdmin(viewer.get());
    }

    private List<ChangeRecord> visible(List<ChangeRecord> records, Optional<PlayerId> viewer) {
        if (everything(viewer)) {
            return records;
        }
        Set<String> shownMods = records.stream()
                        .anyMatch(record ->
                                record.kind() == Kind.MOD || record.mod().isPresent())
                ? modNames(viewer).keySet()
                : Set.of();
        Map<String, Boolean> seen = new HashMap<>();
        return records.stream()
                .filter(record -> !record.adminOnly()
                        && record.mod()
                                .map(mod -> shownMods.contains(mod.modId().toLowerCase(Locale.ROOT)))
                                .orElse(true)
                        && switch (record.kind()) {
                            case MOD -> shownMods.contains(record.target().toLowerCase(Locale.ROOT));
                            case SETTING ->
                                seen.computeIfAbsent(
                                        "s" + record.target(), key -> mayView(settings, record.target(), viewer));
                            case SERVER_CONFIG ->
                                seen.computeIfAbsent(
                                        "c" + record.target(), key -> mayView(serverConfig, record.target(), viewer));
                            case PERMISSION ->
                                !record.target().startsWith(SettingPermissionPolicy.SETTING)
                                        || seen.computeIfAbsent("p" + record.target(), key -> {
                                            String id =
                                                    record.target().substring(SettingPermissionPolicy.SETTING.length());
                                            return mayView(settings, id, viewer) || mayView(serverConfig, id, viewer);
                                        });
                            case LAYER -> mayView(settings, layerTargetId(record.target()), viewer);
                            default -> true;
                        })
                .toList();
    }

    private boolean mayView(SettingsEditor editor, String target, Optional<PlayerId> viewer) {
        return SettingId.parse(target)
                .flatMap(id -> editor.read(id, Optional.empty()))
                .map(snapshot -> policy.rights(viewer, snapshot.definition()) != SettingRights.NONE)
                .orElse(false);
    }

    private Map<String, String> modNames(Optional<PlayerId> viewer) {
        Map<String, String> names = new HashMap<>();
        mods.viewedBy(viewer)
                .list()
                .forEach(entry -> names.putIfAbsent(
                        entry.mod().id().toLowerCase(Locale.ROOT), entry.mod().name()));
        return names;
    }

    /** How long {@link #rollback} waits for a slow world before it says so; the undo is still recorded when done. */
    public void waitAtMost(java.time.Duration wait) {
        syncWait = wait;
    }

    /**
     * Rolls back and waits for the answer: at most {@code waitAtMost} for a spawn or weather undo, which needs a
     * world's own thread. Never call it from a world's thread; use {@link #rollbackLater}.
     */
    public Result<String> rollback(long id, Optional<PlayerId> who, Actor actor, Translator tr) {
        CompletableFuture<Result<String>> later = rollbackLater(id, who, actor, tr);
        if (later.isDone()) {
            return later.join();
        }
        try {
            return later.get(syncWait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            return Result.failure(
                    Error.failure(
                            "History.UndoSlow",
                            Text.key(
                                    "controlcore.errors.history.undo_slow",
                                    "The world is slow to answer. The undo is recorded in History when it is done; look there before trying again.")));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.failure(UndoRefusals.interrupted());
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
    }

    /**
     * Rolls back without holding the caller: what is not about a world's thread is answered at once, a spawn or
     * weather undo when the world has done it. What the caller can throw is thrown here, as for {@link #rollback}.
     */
    public CompletableFuture<Result<String>> rollbackLater(
            long id, Optional<PlayerId> who, Actor actor, Translator tr) {
        Error unknown = Error.notFound(
                "History.Unknown",
                Text.key("controlcore.errors.history.unknown", "There is no change #{id}.")
                        .with("id", id));
        Optional<ChangeRecord> found = history.find(id);
        if (found.isEmpty()) {
            return CompletableFuture.completedFuture(Result.failure(unknown));
        }
        ChangeRecord record = found.get();
        if (!mayRollBack(who)) {
            return CompletableFuture.completedFuture(Result.failure(Error.forbidden(
                    "History.Forbidden",
                    Text.key("controlcore.errors.history.forbidden", "You may not roll changes back."))));
        }
        if (visible(List.of(record), who).isEmpty()) {
            return CompletableFuture.completedFuture(Result.failure(unknown));
        }
        if (record.mod().isEmpty() && (record.kind() == Kind.SPAWN || record.kind() == Kind.WEATHER)) {
            // The world answers later, so the entry is held until it has: a second press or admin is refused.
            if (!undoing.add(id)) {
                return CompletableFuture.completedFuture(Result.failure(busy()));
            }
            CompletableFuture<Result<String>> later;
            try {
                // Only asked once the entry is held, so an undo that finished a moment ago cannot be missed.
                if (history.rolledBack(id)) {
                    undoing.remove(id);
                    return CompletableFuture.completedFuture(already(id));
                }
                // These need a world's own thread: no thread of ours waits for it.
                later = ChangeContext.rollingBack(
                                actor,
                                id,
                                () -> record.kind() == Kind.SPAWN
                                        ? spawn.rollback(record.target(), record.oldValue(), record.newValue(), who)
                                        : weather.rollback(record.target(), record.oldValue(), record.newValue(), who))
                        .thenApply(done -> finished(record, done, tr));
            } catch (Throwable e) {
                undoing.remove(id);
                throw e;
            }
            // Released when the answer is in, whatever it is, so a failed undo can be tried again.
            return later.whenComplete((ignored, failure) -> undoing.remove(id));
        }
        if (history.rolledBack(id)) {
            return CompletableFuture.completedFuture(already(id));
        }
        // A mod's handler is not run inside the rollback context: what it changes through our API is its own change.
        Result<?> done = record.mod().isPresent()
                ? undo(record, who, actor)
                : ChangeContext.rollingBack(actor, id, () -> apply(record, who));
        return CompletableFuture.completedFuture(finished(record, done, tr));
    }

    private static Error busy() {
        return Error.conflict(
                "History.Busy",
                Text.key("controlcore.errors.history.busy", "That change is being rolled back right now."));
    }

    private Result<String> finished(ChangeRecord record, Result<?> done, Translator tr) {
        long id = record.id();
        if (done.isSuccess() && done.value() instanceof BackupService.Copying copying) {
            return Result.success(copying.text());
        }
        if (record.mod().isPresent()) {
            String what = tr.translate(record.mod().get().what());
            return done.map(ignored -> tr.t("controlcore.history.undone", "id", id, "what", what));
        }
        return done.map(ignored -> tr.t(
                "controlcore.history.rolled_back",
                "id",
                id,
                "what",
                what(record, tr),
                "value",
                shown(record.kind(), record.target(), record.oldValue(), tr)));
    }

    private Result<?> undo(ChangeRecord record, Optional<PlayerId> who, Actor actor) {
        ModEntry entry = record.mod().orElseThrow();
        String mod = entry.modId();
        if (entry.undo().isEmpty()) {
            return apply(record, who);
        }
        Result<Boolean> admin = admin(who);
        if (!admin.isSuccess()) {
            return admin;
        }
        Optional<HistoryApi.UndoHandler> handler = history.undoer(mod);
        if (handler.isEmpty() || catalog.runningId(mod).isEmpty()) {
            return Result.failure(Error.conflict(
                    "History.ModGone",
                    Text.key("controlcore.errors.history.mod_gone", "{mod} is not there to undo this.")
                            .with("mod", mod)));
        }
        if (!undoing.add(record.id())) {
            return Result.failure(busy());
        }
        try {
            Set<Long> rolledBack = history.rolledBackIds();
            if (rolledBack.contains(record.id())) {
                return already(record.id());
            }
            boolean newer = history.of(Kind.MOD_ACTION, record.target()).stream()
                    .anyMatch(other -> other.id() > record.id()
                            && !other.isRollback()
                            && !rolledBack.contains(other.id())
                            && other.mod()
                                    .filter(it -> it.modId().equalsIgnoreCase(mod)
                                            && it.undo().isPresent())
                                    .isPresent());
            if (newer) {
                return Result.failure(UndoRefusals.changedAgain());
            }
            Result<?> done = history.ask(
                    handler.get(),
                    mod,
                    new HistoryApi.UndoRequest(
                            record.id(),
                            who,
                            record.target(),
                            record.oldValue(),
                            record.newValue(),
                            entry.undo().get()));
            if (done.isSuccess()) {
                history.recordUndo(actor, record);
            }
            return done;
        } finally {
            undoing.remove(record.id());
        }
    }

    private static <T> Result<T> already(long id) {
        return Result.failure(Error.validation(
                "History.AlreadyRolledBack",
                Text.key("controlcore.errors.history.already", "Change #{id} was already rolled back.")
                        .with("id", id)));
    }

    private Result<?> apply(ChangeRecord record, Optional<PlayerId> who) {
        String old = record.oldValue();
        return switch (record.kind()) {
            case SETTING -> write(settings, record.target(), old, who);
            case LAYER -> applyLayer(record, who);
            case SERVER_CONFIG -> write(serverConfig, record.target(), old, who);
            case SERVER_KEYS ->
                admin(who)
                        .flatMap(ok -> SettingId.parse(record.target()))
                        .flatMap(id -> keymaps.bindServer(id, old.isEmpty() ? "none" : old));
            case CUSTOM_BIND ->
                admin(who).flatMap(ok -> {
                    String name = record.target().substring(record.target().indexOf(':') + 1);
                    return HistoryValues.bind(old)
                            .<Result<?>>map(
                                    bind -> keymaps.addCustom(name, bind.keys(), bind.command(), bind.runAsServer()))
                            .orElseGet(() -> keymaps.removeCustom(record.target()));
                });
            case PERMISSION ->
                admin(who).flatMap(ok -> {
                    HistoryValues.Rule rule = HistoryValues.rule(old);
                    return policy.replaceRule(record.target(), rule.view(), rule.edit());
                });
            case MOD -> mods.viewedBy(who).setEnabled(record.target(), Boolean.parseBoolean(old));
            case BAN -> admin(who).flatMap(ok -> bans.restore(record.target(), old, who));
            case PLAYER -> players.restore(record.target(), old, record.newValue(), who);
            case GAME_ACTION ->
                admin(who)
                        .flatMap(ok -> SettingId.parse(record.target()))
                        .flatMap(id -> keymaps.setGameAction(
                                id, GameActionMode.parse(old).orElse(GameActionMode.SERVER_SETTING)));
            case MAINTENANCE -> maintenance.rollback(old, who);
            case ANNOUNCEMENT -> announcements.rollback(record.target(), old, who);
            case BACKUP -> backups.rollback(record.target(), old, record.newValue(), who);
            case SHORTCUT -> shortcuts.rollback(old, record.newValue(), who);
            case ALIAS -> aliases.rollback(record.target(), old, who);
            case MOD_ACTION ->
                Result.failure(Error.conflict(
                        "History.NoRollback",
                        Text.key(
                                "controlcore.errors.history.no_rollback",
                                "What a mod did can't be rolled back here.")));
            case AUTOMATION ->
                Result.failure(Error.conflict(
                        "Automation.NoRollback",
                        Text.key(
                                "controlcore.errors.automation.no_rollback",
                                "A loop breaker switched this rule off; turn it on again on the Automation page.")));
            case CLAIM -> claims.rollback(record.target(), old, who);
            case FREQUENCY -> frequencies.rollback(record.target(), old, who);
            case SNAPSHOT_FILE ->
                Result.failure(Error.conflict(
                        "History.NoRollback",
                        Text.key(
                                "controlcore.errors.history.snapshot_file",
                                "A file that was written or read can't be rolled back; delete the snapshot instead.")));
            case SLOWDOWN ->
                Result.failure(Error.conflict(
                        "Slowdown.NoRollback",
                        Text.key(
                                "controlcore.errors.slowdown.no_rollback",
                                "This can't be rolled back. Use Restore now instead.")));
            case WARP -> warps.rollback(record.target(), old, record.newValue(), who);
            case SPAWN, WEATHER -> throw new IllegalStateException("a world's undo is answered by rollbackLater");
            case TIME ->
                Result.failure(
                        Error.conflict(
                                "Time.NoRollback",
                                Text.key(
                                        "controlcore.errors.time.no_rollback",
                                        "A change of the time can't be undone. Set the time or the pause again on the World tab.")));
            case SAVE ->
                Result.failure(Error.conflict(
                        "Saves.NoRollback",
                        Text.key(
                                "controlcore.errors.saves.no_rollback",
                                "Deleting a copy of a save can't be rolled back.")));
        };
    }

    private Result<?> write(SettingsEditor editor, String target, String value, Optional<PlayerId> who) {
        return SettingId.parse(target).flatMap(id -> policy.editor(editor, who).write(id, Optional.empty(), value));
    }

    /**
     * Restores one layer exactly: writes back the old value, or removes the layer when the entry held no value.
     * The same admin-or-console permission check applies as when the change was made.
     */
    private Result<?> applyLayer(ChangeRecord record, Optional<PlayerId> who) {
        Result<Void> may = policy.mayChangeLayer(who);
        if (may.isFailure()) {
            return may;
        }
        String[] parts = record.target().split(HistoryModule.LAYER_SEPARATOR, -1);
        SettingId id = SettingId.of(parts[0]);
        SettingLayer layer = SettingLayer.valueOf(parts[1]);
        String world = parts.length > 2 ? parts[2] : null;
        Optional<String> old = HistoryValues.layer(record.oldValue());
        if (old.isEmpty()) {
            // Had no value: remove the layer.
            return layer == SettingLayer.SERVER ? settings.resetServerDefault(id) : settings.resetWorld(id, world);
        }
        return layer == SettingLayer.SERVER
                ? settings.writeServerDefault(id, old.get())
                : settings.writeWorld(id, world, old.get());
    }

    /** The setting id part of a layered history target. */
    private static String layerTargetId(String target) {
        int sep = target.indexOf(HistoryModule.LAYER_SEPARATOR);
        return sep < 0 ? target : target.substring(0, sep);
    }

    private Result<Boolean> admin(Optional<PlayerId> who) {
        if (who.isEmpty() || policy.isAdmin(who.get())) {
            return Result.success(true);
        }
        return Result.failure(Error.forbidden(
                "History.AdminOnly",
                Text.key("controlcore.errors.history.admin_only", "Only admins can roll this change back.")));
    }

    private HistoryView.Entry entry(
            ChangeRecord record,
            Translator tr,
            boolean rolledBack,
            boolean mayRollBack,
            Map<String, String> modNames,
            Map<String, String> recorders) {
        Optional<Error> playerRefusal =
                record.kind() == Kind.PLAYER ? players.undoRefusal(record.target()) : Optional.empty();
        return new HistoryView.Entry(
                record.id(),
                record.kind(),
                record.target(),
                WHEN.format(record.at().atZone(ZoneId.systemDefault())),
                record.mod()
                        .map(mod -> recorder(mod, record.actor(), recorders, tr))
                        .orElseGet(() -> who(record.actor(), tr)),
                tr.t("controlcore.history.source." + record.source().name().toLowerCase(Locale.ROOT)),
                record.kind() == Kind.MOD
                        ? modNames.getOrDefault(record.target().toLowerCase(Locale.ROOT), record.target())
                        : record.mod().map(mod -> tr.translate(mod.what())).orElseGet(() -> what(record, tr)),
                shown(record.kind(), record.target(), record.oldValue(), tr),
                shown(record.kind(), record.target(), record.newValue(), tr),
                record.restart(),
                record.isRollback(),
                rolledBack,
                !rolledBack && mayRollBack && playerRefusal.isEmpty() && holdsEnough(record),
                rolledBack
                        ? ""
                        : playerRefusal
                                .map(tr::error)
                                .orElseGet(() -> holdsEnough(record) ? "" : tr.t("controlcore.history.no_undo_why")));
    }

    /** Whether the entry holds the whole old state its undo puts back; false for an older or damaged one. */
    private static boolean holdsEnough(ChangeRecord record) {
        return switch (record.kind()) {
            case WARP -> WarpService.holdsEnough(record.oldValue(), record.newValue());
            case SPAWN -> SpawnService.holdsEnough(record.oldValue(), record.newValue());
            case WEATHER -> WeatherService.holdsEnough(record.oldValue(), record.newValue());
            default -> true;
        };
    }

    /** Always the mod first, so its entry never reads as a player's own change or one of ours. */
    private static String recorder(ModEntry entry, Actor actor, Map<String, String> names, Translator tr) {
        String id = entry.modId();
        String mod = shownName(id, names.getOrDefault(id.toLowerCase(Locale.ROOT), id));
        return actor.player().isEmpty() ? mod : tr.t("controlcore.history.mod_for", "mod", mod, "player", actor.name());
    }

    /** The id always beside the name, since a name can be made to look like anybody's. */
    private static String shownName(String id, String name) {
        String shown = name.strip();
        return name.equals(id) || shown.isEmpty() || !Names.plain(shown) ? id : shown + " (" + id + ")";
    }

    public String who(Actor actor, Translator tr) {
        return actor.isMod() ? tr.t("controlcore.history.by_mod") : actor.name();
    }

    public String what(ChangeRecord record, Translator tr) {
        return what(record.kind(), record.target(), tr);
    }

    public String what(ChangeRecord.Kind kind, String target, Translator tr) {
        return switch (kind) {
            case SETTING -> settingName(settings, target, tr);
            case SERVER_CONFIG -> settingName(serverConfig, target, tr);
            case SERVER_KEYS ->
                tr.t(
                        "controlcore.history.what.keys",
                        "name",
                        SettingId.parse(target)
                                .map(id -> keymaps.find(id)
                                        .map(action -> tr.translate(action.nameText()))
                                        .orElse(target))
                                .orElse(target));
            case CUSTOM_BIND ->
                tr.t("controlcore.history.what.custom_bind", "name", target.substring(target.indexOf(':') + 1));
            case GAME_ACTION ->
                tr.t(
                        "controlcore.history.what.game_action",
                        "name",
                        SettingId.parse(target)
                                .map(id -> keymaps.find(id)
                                        .map(action -> tr.translate(action.nameText()))
                                        .orElse(target))
                                .orElse(target));
            case PERMISSION -> tr.t("controlcore.history.what.permission", "target", permissionTarget(target, tr));
            case BAN -> bans.what(target, tr);
            case PLAYER -> players.what(target, tr);
            case MOD ->
                mods.viewedBy(Optional.empty()).list().stream()
                        .filter(entry -> entry.mod().id().equalsIgnoreCase(target))
                        .findFirst()
                        .map(entry -> entry.mod().name())
                        .orElse(target);
            case MAINTENANCE -> tr.t("controlcore.history.what.maintenance");
            case ANNOUNCEMENT -> announcements.what(target, tr);
            case BACKUP -> backups.what(target, tr);
            case SAVE -> tr.t("controlcore.history.what.save_copy", "id", target);
            case SHORTCUT -> tr.t("controlcore.history.what.shortcut", "name", target);
            case ALIAS -> tr.t("controlcore.history.what.alias", "name", target);
            case CLAIM -> claims.what(target, tr);
            case WARP -> tr.t("controlcore.history.what.warp", "name", target);
            case SPAWN -> tr.t("controlcore.history.what.spawn", "world", target);
            case TIME -> tr.t("controlcore.history.what.time", "world", target);
            case WEATHER -> tr.t("controlcore.history.what.weather", "world", target);
            case MOD_ACTION -> target;
            case LAYER -> {
                String[] parts = target.split(HistoryModule.LAYER_SEPARATOR, -1);
                yield settingName(settings, parts[0], tr) + " · "
                        + (parts.length > 2 ? parts[2] : tr.t("controlcore.panel.layer.server_label"));
            }
            case FREQUENCY -> frequencies.what(target, tr);
            case SLOWDOWN ->
                target.startsWith("spawning:")
                        ? tr.t("controlcore.history.what.slowdown_spawning", "world", target.substring(9))
                        : tr.t(
                                target.equals("pause")
                                        ? "controlcore.history.what.slowdown_pause"
                                        : "controlcore.history.what.slowdown_view");
            case AUTOMATION -> tr.t("controlcore.history.what.automation", "rule", target);
            case SNAPSHOT_FILE -> tr.t("controlcore.history.what.snapshot_file", "name", target);
        };
    }

    public String shown(ChangeRecord.Kind kind, String value, Translator tr) {
        return shown(kind, "", value, tr);
    }

    public String shown(ChangeRecord.Kind kind, String target, String value, Translator tr) {
        return switch (kind) {
            case CUSTOM_BIND ->
                HistoryValues.bind(value)
                        .map(bind -> tr.t(
                                bind.runAsServer()
                                        ? "controlcore.history.value.bind_server"
                                        : "controlcore.history.value.bind",
                                "keys",
                                bind.keys(),
                                "command",
                                bind.command()))
                        .orElse(tr.t("controlcore.history.value.none"));
            case PERMISSION -> {
                HistoryValues.Rule rule = HistoryValues.rule(value);
                if (rule.view().isEmpty() && rule.edit().isEmpty()) {
                    yield tr.t("controlcore.history.value.default_rule");
                }
                String fallback = tr.t("controlcore.history.value.inherit");
                yield tr.t(
                        "controlcore.history.value.rule",
                        "view",
                        rule.view().isEmpty() ? fallback : rule.view(),
                        "edit",
                        rule.edit().isEmpty() ? fallback : rule.edit());
            }
            case MAINTENANCE ->
                tr.t("on".equals(value) ? "controlcore.history.value.on" : "controlcore.history.value.off");
            case ANNOUNCEMENT -> announcements.shown(target, value, tr);
            case BACKUP -> backups.shown(value, tr);
            case SHORTCUT -> shortcuts.shown(value, tr);
            case ALIAS -> aliases.shown(value, tr);
            case SNAPSHOT_FILE ->
                tr.t(
                        value.equals("exported")
                                ? "controlcore.history.value.snapshot_exported"
                                : "controlcore.history.value.snapshot_imported");
            case CLAIM -> claims.shown(target, value, tr);
            case FREQUENCY -> frequencies.shown(value, tr);
            case SLOWDOWN ->
                value.equals("on") || value.equals("off") ? tr.t("controlcore.history.value." + value) : value;
            case SAVE -> SaveAdmin.DELETED.equals(value) ? tr.t("controlcore.history.value.save_copy_deleted") : value;
            case WARP ->
                value.isEmpty()
                        ? tr.t("controlcore.history.value.warp_none")
                        : Warps.Warp.parse(value).map(Warps.Warp::where).orElse(value);
            case SPAWN ->
                Spawns.Whole.parse(value)
                        .map(whole -> whole.provider().isEmpty()
                                ? tr.t("controlcore.history.value.spawn_default")
                                : whole.where())
                        .orElse(value.isEmpty() ? tr.t("controlcore.history.value.spawn_default") : value);
            case TIME -> time(value, tr);
            case WEATHER -> weather(value, tr);
            case LAYER ->
                HistoryValues.layer(value)
                        .map(text -> text.isEmpty() ? tr.t("controlcore.history.value.empty") : text)
                        .orElseGet(() -> tr.t("controlcore.panel.layer.not_set"));
            case MOD ->
                tr.t(Boolean.parseBoolean(value) ? "controlcore.history.value.on" : "controlcore.history.value.off");
            case BAN -> bans.shown(value, tr);
            case PLAYER -> players.shown(target, value, tr);
            case GAME_ACTION ->
                tr.t("controlcore.keys.game_action."
                        + GameActionMode.parse(value)
                                .orElse(GameActionMode.SERVER_SETTING)
                                .id());
            default -> value.isEmpty() ? tr.t("controlcore.history.value.empty") : value;
        };
    }

    /** A stored time, {@code 14:30|3|paused}, as words. */
    private static String time(String value, Translator tr) {
        String[] parts = value.split("\\|", -1);
        if (parts.length != 3) {
            return value;
        }
        return tr.t(
                parts[2].isEmpty() ? "controlcore.history.value.time" : "controlcore.history.value.time_paused",
                "time",
                parts[0],
                "day",
                parts[1]);
    }

    /** A stored weather, {@code forced|saved} with an empty part for none, as words. */
    private static String weather(String value, Translator tr) {
        String[] parts = value.split("\\|", -1);
        if (parts.length != 2) {
            return value;
        }
        String forced = parts[0].isEmpty() ? tr.t("controlcore.history.value.weather_normal") : parts[0];
        if (parts[1].equals(parts[0])) {
            return forced;
        }
        return parts[1].isEmpty()
                ? tr.t("controlcore.history.value.weather_unsaved", "weather", forced)
                : tr.t("controlcore.history.value.weather_saved", "weather", forced, "saved", parts[1]);
    }

    private String permissionTarget(String target, Translator tr) {
        if (target.startsWith(SettingPermissionPolicy.SETTING)) {
            String id = target.substring(SettingPermissionPolicy.SETTING.length());
            String name = settingName(settings, id, tr);
            return name.equals(id) ? settingName(serverConfig, id, tr) : name;
        }
        return target;
    }

    private static String settingName(SettingsEditor editor, String target, Translator tr) {
        return SettingId.parse(target)
                .flatMap(id -> editor.read(id, Optional.empty()))
                .map(snapshot -> snapshot.definition().heading(tr) + " · "
                        + tr.translate(snapshot.definition().nameText()))
                .orElse(target);
    }
}
