package net.ofatech.controlcore.application.controlpanel;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.api.NotificationsApi;
import net.ofatech.controlcore.application.automation.ActionRegistry;
import net.ofatech.controlcore.application.automation.AutomationService;
import net.ofatech.controlcore.application.automation.AutomationSettings;
import net.ofatech.controlcore.application.automation.NotificationService;
import net.ofatech.controlcore.application.automation.Recipients;
import net.ofatech.controlcore.application.automation.SessionService;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.diagnostics.DiagnosticsService;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.application.health.LagSpikeRecorder;
import net.ofatech.controlcore.application.health.LagSpikeSettings;
import net.ofatech.controlcore.application.health.SpikeActivity;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.history.HistoryEditor;
import net.ofatech.controlcore.application.keymaps.KeymapRegistry;
import net.ofatech.controlcore.application.keymaps.KeymapsEditor;
import net.ofatech.controlcore.application.mods.ModsEditor;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.application.settings.DefaultsService;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.settings.PermissionsEditor;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.snapshot.ProfileService;
import net.ofatech.controlcore.application.snapshot.SnapshotService;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.ModSettings;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.ServerSettings;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView.Section;
import net.ofatech.controlcore.domain.model.health.LagSpike;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;
import net.ofatech.controlcore.domain.model.settings.PermissionsView;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.ports.game.Bans;
import net.ofatech.controlcore.domain.ports.game.InputProbe;
import net.ofatech.controlcore.domain.ports.game.KeyDetections;
import net.ofatech.controlcore.domain.ports.game.Worlds;
import net.ofatech.controlcore.domain.ports.system.LagSpikeStore;
import net.ofatech.controlcore.domain.result.ErrorType;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakeActiveProfileStore;
import net.ofatech.controlcore.fakes.FakeAutomationRuleStore;
import net.ofatech.controlcore.fakes.FakeChangeLogStore;
import net.ofatech.controlcore.fakes.FakeClock;
import net.ofatech.controlcore.fakes.FakeCustomKeyBindStore;
import net.ofatech.controlcore.fakes.FakeKeyBindStore;
import net.ofatech.controlcore.fakes.FakeKeyGameActionStore;
import net.ofatech.controlcore.fakes.FakeMessenger;
import net.ofatech.controlcore.fakes.FakeModCatalog;
import net.ofatech.controlcore.fakes.FakePlayerContext;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.FakePlayers;
import net.ofatech.controlcore.fakes.FakeReportWriter;
import net.ofatech.controlcore.fakes.FakeServerConfiguration;
import net.ofatech.controlcore.fakes.FakeServerHealth;
import net.ofatech.controlcore.fakes.FakeSettingLayers;
import net.ofatech.controlcore.fakes.FakeSettingPermissionStore;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.FakeSettings;
import net.ofatech.controlcore.fakes.FakeSnapshotStore;
import net.ofatech.controlcore.fakes.RecordingChangeRecorder;
import net.ofatech.controlcore.fakes.RecordingCommandRunner;
import net.ofatech.controlcore.fakes.RecordingControlPanelView;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.fakes.TestTexts;
import org.junit.jupiter.api.Test;

class ControlPanelServiceTest {

    private static final ServerSettings SERVER =
            new ServerSettings("Caitos Hytale Server", "WELCOME", true, 10, 5, Duration.ofMinutes(10));

    private final FakeSettings settings = new FakeSettings();
    private final FakePlayers players = new FakePlayers();
    private final RecordingControlPanelView builtIn = new RecordingControlPanelView();
    private final PlayerInfo admin = players.join("Admin");
    private final List<LagSpike> savedSpikes = new ArrayList<>();
    private LagSpikeRecorder spikeMonitor;
    private DiagnosticsService diagnosticsService;

    private static final NotificationsApi NO_NOTIFICATIONS = new NotificationsApi() {
        public NotificationsApi actingFor(PlayerId player) {
            return this;
        }

        public void message(PlayerId player, String text) {}

        public void message(PlayerId player, String text, String color) {}

        public void broadcast(String text) {}

        public void toAdmins(String text) {}

        public void title(PlayerId player, String title, String subtitle) {}

        public void titleAll(String title, String subtitle) {}

        public void toast(PlayerId player, String title, String text, ToastLevel level, int seconds) {}

        public void toastAll(String title, String text, ToastLevel level, int seconds) {}

        public void warning(PlayerId player, String id, String text, ToastLevel level, int seconds) {}

        public void warningAll(String id, String text, ToastLevel level, int seconds) {}

        public void clearWarning(PlayerId player, String id) {}

        public void clearWarningAll(String id) {}

        public void toastAdmins(String title, String text, ToastLevel level, int seconds) {}

        public void warningAdmins(String id, String text, ToastLevel level, int seconds) {}

        public void clearWarningAdmins(String id) {}
    };
    private SettingsRegistry registry;
    private boolean debugAllowed = true;
    private boolean stillAdmin = true;
    private final FakeModCatalog catalog = new FakeModCatalog();
    private final InputProbe probe = new InputProbe() {
        @Override
        public boolean toggle(PlayerId player) {
            return true;
        }

        @Override
        public boolean isOn(PlayerId player) {
            return false;
        }

        @Override
        public Result<Void> openKeyTest(PlayerId player, String target) {
            return Result.success();
        }
    };

    private ControlPanelService service() {
        RecordingLog log = new RecordingLog();
        DomainEventBus bus = new DomainEventBus(log);
        registry = new SettingsRegistry(
                new FakeSettingStore(),
                new FakePlayerData(),
                bus,
                bus,
                log,
                new ModNames(),
                new FakePlayerContext(),
                new FakePlayers(),
                new FakeSettingLayers());
        var server = new FakeServerConfiguration(SERVER);
        var guide = new net.ofatech.controlcore.application.guide.GuideService(
                new net.ofatech.controlcore.application.guide.GuideContent(log),
                null,
                new net.ofatech.controlcore.application.guide.GuideSettings(registry),
                null,
                null,
                bus,
                null);
        var modNames = new ModNames();
        var keyRegistry = new KeymapRegistry(
                new FakeKeyBindStore(),
                new FakeCustomKeyBindStore(),
                new FakeKeyGameActionStore(),
                new FakePlayerData(),
                (player, node) -> true,
                log,
                ChangeRecorder.NONE);
        var policy = new SettingPermissionPolicy(
                new FakeSettingPermissionStore(), (player, node) -> stillAdmin, registry, ChangeRecorder.NONE);
        var serverConfig = new ServerConfigEditor(
                server, Worlds.NONE, bus, bus, new net.ofatech.controlcore.fakes.FakeServerBackups(), log);
        var mods = new ModsEditor(catalog, registry, keyRegistry, modNames, policy, log, ChangeRecorder.NONE);
        var changes = new ChangeHistory(new FakeChangeLogStore(), new FakeClock(), bus, log);
        var bans = new BansService(
                Bans.NONE,
                changes,
                policy,
                (player, node) -> true,
                TestTexts.of(registry, players),
                new FakeClock(),
                registry);
        var sessions = new SessionService(
                new FakePlayerData(),
                players,
                new FakeClock(),
                player -> net.ofatech.controlcore.domain.ports.game.PlayerContext.Context.UNKNOWN,
                null,
                new FakePlayerContext());
        var hud = new net.ofatech.controlcore.application.hud.HudService(
                registry,
                (player, hide, show) -> java.util.concurrent.CompletableFuture.completedFuture(true),
                players,
                player -> net.ofatech.controlcore.domain.ports.game.PlayerContext.Context.UNKNOWN,
                log,
                new FakeClock(),
                null);
        var notifications = new NotificationService(
                new FakeMessenger(),
                players,
                policy,
                new net.ofatech.controlcore.fakes.FakeOverlayDisplay(),
                new net.ofatech.controlcore.fakes.FakeScheduler(),
                registry,
                hud,
                null);
        var playerData = new FakePlayerData();
        var access = new net.ofatech.controlcore.fakes.FakeAccessLists();
        var playerAdminPort = new net.ofatech.controlcore.fakes.FakePlayerAdmin();
        var texts = TestTexts.of(registry, players);
        var playersChanges = new net.ofatech.controlcore.application.players.PlayersChanges(bans, log);
        var guard = new net.ofatech.controlcore.application.players.PlayerRights(policy, (player, node) -> true, bans);
        var directory =
                new net.ofatech.controlcore.application.players.PlayerDirectory(players, playerData, bans, access);
        var chat = new net.ofatech.controlcore.application.players.RecentChat(
                net.ofatech.controlcore.domain.ports.game.ChatGate.NONE, new FakeClock());
        var notices =
                new net.ofatech.controlcore.application.players.PlayerNotices(directory, texts, notifications, log);
        var worldsService = new net.ofatech.controlcore.application.worlds.WorldsService(
                registry,
                serverConfig,
                Worlds.NONE,
                net.ofatech.controlcore.domain.ports.game.PlayerTuning.NONE,
                players,
                new net.ofatech.controlcore.fakes.FakeScheduler(),
                new net.ofatech.controlcore.application.worlds.MovementFactors(
                        new net.ofatech.controlcore.fakes.FakeModCatalog(), log));
        var moderation = new net.ofatech.controlcore.application.players.PlayerModeration(
                directory,
                guard,
                notices,
                playerData,
                playerAdminPort,
                worldsService,
                changes,
                new FakeClock(),
                new net.ofatech.controlcore.fakes.FakeScheduler(),
                playersChanges);
        var playerAccess = new net.ofatech.controlcore.application.players.PlayerAccess(
                directory, guard, access, changes, playersChanges, serverConfig, policy);
        var control = new net.ofatech.controlcore.application.players.PlayerControl(
                directory,
                guard,
                notices,
                playerAdminPort,
                moderation,
                changes,
                playersChanges,
                new net.ofatech.controlcore.fakes.FakeScheduler(),
                log);
        var listing = new net.ofatech.controlcore.application.players.PlayerListing(
                players,
                playerData,
                directory,
                moderation,
                playerAdminPort,
                access,
                sessions,
                bans,
                chat,
                new FakeClock(),
                worldsService);
        var deathRules = new net.ofatech.controlcore.application.players.PlayerDeathRules(
                directory, guard, playerData, serverConfig, changes, playersChanges, log);
        var moderationRecords = new net.ofatech.controlcore.application.players.ModerationService(
                new net.ofatech.controlcore.fakes.FakeModerationStore(),
                guard,
                directory,
                playerData,
                changes,
                new FakeClock(),
                chat,
                new net.ofatech.controlcore.application.players.WarningSteps(
                        registry, new net.ofatech.controlcore.fakes.FakeSettingStore()),
                moderation,
                bans,
                new net.ofatech.controlcore.application.event.DomainEventBus(log),
                log,
                texts,
                players,
                NO_NOTIFICATIONS);
        var playerAdmin = new net.ofatech.controlcore.application.players.PlayersService(
                playersChanges,
                guard,
                listing,
                moderation,
                playerAccess,
                control,
                deathRules,
                bans,
                moderationRecords,
                texts,
                net.ofatech.controlcore.domain.ports.game.ChatGate.NONE,
                net.ofatech.controlcore.domain.ports.game.DeathGate.NONE,
                new net.ofatech.controlcore.application.players.ChatFilter(
                        registry,
                        guard,
                        notices,
                        moderation,
                        texts,
                        new net.ofatech.controlcore.fakes.FakeClock(),
                        log),
                null);
        var maintenance = new net.ofatech.controlcore.application.maintenance.MaintenanceService(
                new net.ofatech.controlcore.fakes.FakeMaintenanceStore(),
                net.ofatech.controlcore.domain.ports.game.JoinGate.NONE,
                players,
                playerAdminPort,
                (player, node) -> true,
                policy,
                serverConfig,
                changes,
                new FakeClock(),
                texts,
                log,
                new net.ofatech.controlcore.fakes.FakeScheduler(),
                playersChanges);
        var placeholders = new net.ofatech.controlcore.application.automation.ServerPlaceholders(
                players, new FakeServerHealth(), new FakeClock());
        var announcements = new net.ofatech.controlcore.application.automation.AnnouncementService(
                new net.ofatech.controlcore.fakes.FakeAnnouncementStore(),
                notifications,
                placeholders,
                players,
                policy,
                (player, node) -> true,
                changes,
                new FakeClock(),
                texts);
        var backups = new net.ofatech.controlcore.application.backups.BackupService(
                new net.ofatech.controlcore.fakes.FakeServerBackups(),
                new net.ofatech.controlcore.fakes.FakePendingRestoreStore(),
                (player, node) -> true,
                policy,
                serverConfig,
                changes,
                new net.ofatech.controlcore.fakes.FakeMessenger(),
                notifications,
                new net.ofatech.controlcore.fakes.FakeServerControl(),
                new FakeClock(),
                texts,
                log);
        var restart = new net.ofatech.controlcore.application.restart.RestartService(
                new net.ofatech.controlcore.application.restart.RestartSettings(registry),
                backups,
                new net.ofatech.controlcore.fakes.FakeServerControl(),
                players,
                playerAdminPort,
                notifications,
                new net.ofatech.controlcore.fakes.FakeMessenger(),
                (player, node) -> true,
                policy,
                new FakeClock(),
                texts,
                log);
        var saves = new net.ofatech.controlcore.application.saves.SavesService(
                new net.ofatech.controlcore.infrastructure.persistence.DiskSaveFiles(log),
                new net.ofatech.controlcore.infrastructure.persistence.GsonSaveText(),
                playerData,
                List::of,
                log);
        var shortcuts = new net.ofatech.controlcore.application.hub.ShortcutService(
                saves,
                new net.ofatech.controlcore.infrastructure.persistence.GsonShortcutFile(
                        java.nio.file.Path.of("build", "tmp", "shortcuts", java.util.UUID.randomUUID() + ".json")),
                policy,
                new RecordingCommandRunner(),
                (who, command) -> true,
                changes,
                new net.ofatech.controlcore.application.event.DomainEventBus(log),
                log);
        var acts = new net.ofatech.controlcore.application.players.PlayerActService(
                policy, new net.ofatech.controlcore.application.players.PlayerActSettings(registry), modNames, log);
        var stops = new net.ofatech.controlcore.application.players.PlayerActRefusals(
                acts,
                new net.ofatech.controlcore.application.players.PlayerActNotice(
                        texts, new FakeMessenger(), new FakeClock()));
        var claims = new net.ofatech.controlcore.application.claims.ClaimService(
                new net.ofatech.controlcore.infrastructure.persistence.GsonClaimFile(
                        java.nio.file.Path.of("build", "tmp", "claims", java.util.UUID.randomUUID() + ".json")),
                saves,
                new net.ofatech.controlcore.infrastructure.persistence.DiskSaveFiles(log),
                new net.ofatech.controlcore.infrastructure.persistence.GsonSaveText(),
                new net.ofatech.controlcore.application.claims.ClaimSettings(registry),
                policy,
                directory,
                new net.ofatech.controlcore.application.links.LinksService(
                        registry,
                        catalog,
                        new net.ofatech.controlcore.application.event.DomainEventBus(log),
                        policy,
                        texts,
                        log),
                acts,
                changes,
                new net.ofatech.controlcore.application.event.DomainEventBus(log),
                new FakeClock(),
                log);
        var frequencies = new net.ofatech.controlcore.application.frequencies.FrequencyService(
                new net.ofatech.controlcore.infrastructure.persistence.GsonFrequencyFile(
                        java.nio.file.Path.of("build", "tmp", "frequencies", java.util.UUID.randomUUID() + ".json")),
                saves,
                new net.ofatech.controlcore.infrastructure.persistence.DiskSaveFiles(log),
                policy,
                directory,
                changes,
                new net.ofatech.controlcore.application.event.DomainEventBus(log),
                new FakeClock(),
                log);
        var history = new HistoryEditor(
                changes,
                registry,
                serverConfig,
                keyRegistry,
                policy,
                mods,
                (player, node) -> true,
                TestTexts.of(registry, players),
                bans,
                new net.ofatech.controlcore.application.players.PlayerHistory(
                        moderation, playerAccess, control, deathRules, texts),
                new FakeClock(),
                maintenance,
                announcements,
                backups,
                shortcuts,
                null,
                claims,
                frequencies,
                catalog,
                new net.ofatech.controlcore.application.world.WarpService(
                        new net.ofatech.controlcore.fakes.FakeWarps(),
                        new net.ofatech.controlcore.fakes.FakeCommandPermissions(),
                        control,
                        directory,
                        changes,
                        new net.ofatech.controlcore.fakes.FakeScheduler(),
                        stops,
                        log),
                new net.ofatech.controlcore.application.world.SpawnService(
                        new net.ofatech.controlcore.fakes.FakeSpawns(),
                        new net.ofatech.controlcore.fakes.FakeCommandPermissions(),
                        control,
                        directory,
                        new net.ofatech.controlcore.fakes.FakePlayerTuning(),
                        new net.ofatech.controlcore.fakes.FakePlayers(),
                        changes,
                        new net.ofatech.controlcore.fakes.FakeScheduler(),
                        stops,
                        log),
                new net.ofatech.controlcore.application.world.WeatherService(
                        new net.ofatech.controlcore.fakes.FakeWorldWeathers(),
                        new net.ofatech.controlcore.fakes.FakeCommandPermissions(),
                        changes,
                        new net.ofatech.controlcore.fakes.FakeScheduler(),
                        log));
        var snapshots = new SnapshotService(
                new FakeSnapshotStore(),
                registry,
                serverConfig,
                keyRegistry,
                new FakeCustomKeyBindStore(),
                new FakeSettingPermissionStore(),
                policy,
                mods,
                new FakePlayerData(),
                players,
                (player, node) -> true,
                history,
                TestTexts.of(registry, players),
                new FakeClock(),
                log,
                announcements);
        var profiles = new ProfileService(
                snapshots, serverConfig, new FakeActiveProfileStore(), TestTexts.of(registry, players), log);
        var paths = new net.ofatech.controlcore.fakes.FakeCommandPaths();
        var automation = new AutomationService(
                new FakeAutomationRuleStore(),
                new AutomationSettings(registry),
                new ActionRegistry(paths, new net.ofatech.controlcore.fakes.FakeModLookup()),
                sessions,
                notifications,
                new RecordingChangeRecorder(),
                new RecordingCommandRunner(),
                profiles,
                registry,
                serverConfig,
                policy,
                (player, node) -> true,
                players,
                new FakeServerHealth(),
                new FakeClock(),
                TestTexts.of(registry, players),
                log,
                new Recipients(players, policy, notifications),
                placeholders,
                maintenance,
                announcements,
                backups,
                restart,
                new net.ofatech.controlcore.fakes.FakeScheduler(),
                net.ofatech.controlcore.domain.ports.game.ChatGate.NONE,
                net.ofatech.controlcore.domain.ports.game.DeathGate.NONE,
                new net.ofatech.controlcore.fakes.FakeCommandGate(players, paths),
                paths);
        var keymaps = new KeymapsEditor(keyRegistry, TestTexts.of(registry, players), modNames);
        var permissionRules = new PermissionsEditor(registry, serverConfig, policy);
        var clashes = new net.ofatech.controlcore.application.clashes.ClashesService(
                modNames, policy, TestTexts.of(registry, players), log);
        var chatFilter = new net.ofatech.controlcore.application.players.ChatFilter(
                registry, guard, notices, moderation, texts, new FakeClock(), log);
        var diagnostics = new DiagnosticsService(
                new FakeServerHealth(),
                List::of,
                new FakeReportWriter(),
                mods,
                new net.ofatech.controlcore.application.saves.SaveAdmin(saves, policy, changes, log),
                new net.ofatech.controlcore.application.clashes.ClashesService(
                        new net.ofatech.controlcore.application.settings.ModNames(),
                        policy,
                        TestTexts.of(registry, players),
                        log),
                new net.ofatech.controlcore.application.links.LinksService(
                        registry,
                        catalog,
                        new net.ofatech.controlcore.application.event.DomainEventBus(log),
                        policy,
                        TestTexts.of(registry, players),
                        log),
                policy,
                TestTexts.of(registry, players),
                new FakeClock(),
                log,
                new net.ofatech.controlcore.application.slowdown.SlowdownService(
                        new net.ofatech.controlcore.fakes.FakeLoadControl(),
                        new net.ofatech.controlcore.fakes.FakeSlowdownStore(),
                        new FakeServerHealth(),
                        new FakeClock(),
                        new net.ofatech.controlcore.application.slowdown.SlowdownSettings(registry),
                        serverConfig,
                        new net.ofatech.controlcore.fakes.FakeScheduler(),
                        log,
                        changes,
                        notifications,
                        TestTexts.of(registry, players),
                        bus,
                        policy),
                new net.ofatech.controlcore.application.settings.SettingsCheck(
                        new net.ofatech.controlcore.infrastructure.persistence.JsonSettingsFiles(
                                java.nio.file.Path.of("no-such-directory"), java.util.Map.of(), text -> true),
                        registry,
                        catalog,
                        new net.ofatech.controlcore.fakes.FakeScheduler(),
                        log,
                        java.util.List::of,
                        new net.ofatech.controlcore.fakes.FakeSettingPermissionStore()),
                maintenance,
                acts,
                modNames,
                chatFilter,
                new net.ofatech.controlcore.application.diagnostics.EntityHealthSettings(registry),
                spikeMonitor = new LagSpikeRecorder(
                        new FakeServerHealth(),
                        new LagSpikeStore() {
                            @Override
                            public Optional<List<LagSpike>> load() {
                                return Optional.of(List.copyOf(savedSpikes));
                            }

                            @Override
                            public boolean save(List<LagSpike> spikes) {
                                return true;
                            }

                            @Override
                            public boolean newer() {
                                return false;
                            }
                        },
                        new LagSpikeSettings(registry),
                        SpikeActivity.none(),
                        new FakeClock(),
                        log));
        diagnosticsService = diagnostics;
        var panelSettings = new ControlPanelSettings(registry, settings, new FakePlayerData());
        var home = new net.ofatech.controlcore.application.hub.HomePage(
                clashes,
                modNames,
                log,
                texts,
                bans,
                new net.ofatech.controlcore.application.hub.WaitingService(
                        saves,
                        new net.ofatech.controlcore.infrastructure.persistence.GsonWaitingText(),
                        catalog,
                        new FakeClock(),
                        new net.ofatech.controlcore.application.event.DomainEventBus(log),
                        log,
                        null),
                shortcuts,
                new net.ofatech.controlcore.application.hub.FavouriteService(
                        saves,
                        registry,
                        policy,
                        new net.ofatech.controlcore.application.event.DomainEventBus(log),
                        null),
                new net.ofatech.controlcore.application.hub.AdminCards(
                        panelSettings,
                        playerAdmin,
                        backups,
                        diagnostics,
                        restart,
                        maintenance,
                        serverConfig,
                        mods,
                        new FakeServerHealth(),
                        texts,
                        new FakeClock(),
                        moderationRecords),
                new net.ofatech.controlcore.application.hub.TrackingService(
                        new net.ofatech.controlcore.application.hub.UpcomingService(
                                restart, maintenance, new FakeClock(), null),
                        hud,
                        new net.ofatech.controlcore.fakes.FakeOverlayDisplay(),
                        players,
                        texts,
                        new FakeClock(),
                        null),
                new net.ofatech.controlcore.application.hub.UpcomingService(
                        restart, maintenance, new FakeClock(), null),
                null,
                players,
                new net.ofatech.controlcore.fakes.FakePlayerTuning());
        return new ControlPanelService(
                panelSettings,
                players,
                server,
                builtIn,
                registry,
                serverConfig,
                playerAdmin,
                keymaps,
                policy,
                TestTexts.of(registry, players),
                mods,
                permissionRules,
                probe,
                KeyDetections.NONE,
                (player, node) -> !node.equals("debug") || debugAllowed,
                history,
                snapshots,
                profiles,
                diagnostics,
                automation,
                new DefaultsService(
                        registry,
                        serverConfig,
                        keymaps,
                        policy,
                        permissionRules,
                        snapshots,
                        TestTexts.of(registry, players)),
                new net.ofatech.controlcore.application.hud.HudPrefs(hud),
                maintenance,
                announcements,
                backups,
                restart,
                new net.ofatech.controlcore.application.world.WarpService(
                        new net.ofatech.controlcore.fakes.FakeWarps(),
                        new net.ofatech.controlcore.fakes.FakeCommandPermissions(),
                        control,
                        directory,
                        changes,
                        new net.ofatech.controlcore.fakes.FakeScheduler(),
                        stops,
                        log),
                new net.ofatech.controlcore.application.world.SpawnService(
                        new net.ofatech.controlcore.fakes.FakeSpawns(),
                        new net.ofatech.controlcore.fakes.FakeCommandPermissions(),
                        control,
                        directory,
                        new net.ofatech.controlcore.fakes.FakePlayerTuning(),
                        players,
                        changes,
                        new net.ofatech.controlcore.fakes.FakeScheduler(),
                        stops,
                        log),
                new net.ofatech.controlcore.application.world.TimeService(
                        new net.ofatech.controlcore.fakes.FakeWorldTimes(),
                        new net.ofatech.controlcore.fakes.FakeCommandPermissions(),
                        new net.ofatech.controlcore.application.world.TimeKeepers(
                                new net.ofatech.controlcore.fakes.FakeModCatalog()),
                        changes,
                        new net.ofatech.controlcore.fakes.FakeScheduler(),
                        log),
                new net.ofatech.controlcore.application.world.WeatherService(
                        new net.ofatech.controlcore.fakes.FakeWorldWeathers(),
                        new net.ofatech.controlcore.fakes.FakeCommandPermissions(),
                        changes,
                        new net.ofatech.controlcore.fakes.FakeScheduler(),
                        log),
                new net.ofatech.controlcore.application.hub.HubSessions(
                        new net.ofatech.controlcore.application.event.DomainEventBus(log),
                        playerData,
                        new net.ofatech.controlcore.application.hub.HubPages(
                                clashes,
                                registry,
                                modNames,
                                new net.ofatech.controlcore.application.hub.HubExtensions(
                                        clashes, registry, modNames, log, null),
                                log,
                                new net.ofatech.controlcore.application.hub.HubLater(
                                        new net.ofatech.controlcore.fakes.FakeScheduler(),
                                        new net.ofatech.controlcore.fakes.FakeMessenger(),
                                        new net.ofatech.controlcore.fakes.RecordingControlPanelView(),
                                        log),
                                null),
                        home,
                        new net.ofatech.controlcore.application.hub.ProfileFactsService(
                                clashes, modNames, log, guard, directory, null),
                        null,
                        null,
                        null,
                        moderationRecords,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        guide,
                        null,
                        null),
                null,
                guide);
    }

    @Test
    void theSwitchCanBeChangedLiveThroughTheRegistry() {
        var service = service();

        registry.write(SettingId.of(ControlPanelSettings.ENABLED_ID), Optional.empty(), "false");

        assertThat(service.isAvailable()).isFalse();
        assertThat(service.open(admin.id(), ControlPanelRequest.ALL).error().code())
                .isEqualTo("ControlPanel.Disabled");
    }

    @Test
    void usesTheBuiltInViewWithTheServerSettings() {
        var service = service();

        var result = service.open(admin.id(), ControlPanelRequest.ALL);

        assertThat(result.isSuccess()).isTrue();
        assertThat(builtIn.opened).containsExactly(new RecordingControlPanelView.Opened(admin.id(), SERVER));
        assertThat(builtIn.lastContent.settings().snapshot(SettingScope.SERVER, Optional.empty()))
                .as("an admin sees every server setting")
                .isEqualTo(registry.snapshot(SettingScope.SERVER, Optional.empty()));
        assertThat(builtIn.lastContent.manageKeys()).isTrue();
        assertThat(builtIn.lastContent.serverConfig().snapshot(SettingScope.SERVER, Optional.empty()))
                .extracting(snapshot -> snapshot.id().toString())
                .contains("server:server-name", "server:connection-timeouts.play-timeout", "server:ban-storage");
        assertThat(service.isAvailable()).isTrue();
    }

    @Test
    void adminsGetThePermissionRulesAndTheDebugToolsTheyMayUse() {
        var service = service();

        service.open(admin.id(), ControlPanelRequest.ALL);

        PermissionsView rules = builtIn.lastContent.permissions().orElseThrow();
        assertThat(rules.list())
                .extracting(PermissionsView.Entry::target)
                .contains(
                        "mod:server",
                        "setting:server:server-name",
                        "mod:controlcore",
                        "setting:controlcore:panel-start-tab");
        assertThat(rules.save("setting:server:server-name", "", "staff.name").isSuccess())
                .isTrue();
        assertThat(rules.list())
                .filteredOn(entry -> entry.target().equals("setting:server:server-name"))
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.edit()).isEqualTo("staff.name");
                    assertThat(entry.view()).isEmpty();
                    assertThat(entry.adminRule()).isTrue();
                    assertThat(entry.description()).contains("staff.name");
                });
        assertThat(rules.reset("setting:server:server-name").isSuccess()).isTrue();
        assertThat(rules.list())
                .filteredOn(entry -> entry.target().equals("setting:server:server-name"))
                .singleElement()
                .satisfies(entry -> assertThat(entry.adminRule()).isFalse());
        assertThat(builtIn.lastContent.debug()).isPresent();
    }

    @Test
    void losingAdminWhileThePanelIsOpenTakesAwayPermissionsAndModsRights() {
        catalog.add("Acme:Homes", false);
        var service = service();
        service.open(admin.id(), ControlPanelRequest.ALL);
        PermissionsView rules = builtIn.lastContent.permissions().orElseThrow();
        var mods = builtIn.lastContent.mods();
        assertThat(mods.canManage()).isTrue();

        stillAdmin = false;

        assertThat(rules.save("setting:server:server-name", "", "staff.name")
                        .error()
                        .type())
                .isEqualTo(ErrorType.FORBIDDEN);
        assertThat(rules.reset("setting:server:server-name").error().type()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(mods.canManage()).isFalse();
        assertThat(mods.setEnabled("Acme:Homes", false).error().type()).isEqualTo(ErrorType.FORBIDDEN);
        assertThat(catalog.mods.getFirst().enabledAfterRestart()).isTrue();
    }

    @Test
    void debugToolsNeedTheDebugPermission() {
        debugAllowed = false;
        var service = service();

        service.open(admin.id(), ControlPanelRequest.ALL);

        assertThat(builtIn.lastContent.debug()).isEmpty();
    }

    @Test
    void respectsTheSettingsSwitch() {
        settings.settings = new ModSettings(false);
        var service = service();

        var result = service.open(admin.id(), ControlPanelRequest.ALL);

        assertThat(result.error().code()).isEqualTo("ControlPanel.Disabled");
        assertThat(service.isAvailable()).isFalse();
        assertThat(builtIn.opened).isEmpty();
    }

    @Test
    void preferencesStayAvailableWhenThePanelIsDisabled() {
        settings.settings = new ModSettings(false);
        var service = service();

        var result = service.open(admin.id(), ControlPanelRequest.PLAYER_PREFERENCES);

        assertThat(result.isSuccess()).isTrue();
        assertThat(builtIn.lastRequest).isEqualTo(ControlPanelRequest.PLAYER_PREFERENCES);
    }

    @Test
    void rejectsRequestsWithoutSections() {
        var result = service().open(admin.id(), new ControlPanelRequest(false, false, false));

        assertThat(result.error().code()).isEqualTo("ControlPanel.NothingToShow");
        assertThat(builtIn.opened).isEmpty();
    }

    @Test
    void rejectsPlayersWhoAreNotOnline() {
        var result = service().open(PlayerId.of(UUID.randomUUID()), ControlPanelRequest.ALL);

        assertThat(result.error().type()).isEqualTo(ErrorType.NOT_FOUND);
        assertThat(builtIn.opened).isEmpty();
    }

    @Test
    void twelveSpikesShowTenRowsPlusAMoreButton() {
        savedSpikes.clear();
        Instant base = Instant.parse("2026-10-18T12:00:00Z");
        for (int i = 0; i < 12; i++) {
            savedSpikes.add(new LagSpike(
                    "default",
                    base.minusSeconds((i + 1L) * 3600),
                    base.minusSeconds((i + 1L) * 3600).plusSeconds(20),
                    20,
                    12.0,
                    90.0,
                    3,
                    100,
                    ""));
        }
        service();
        spikeMonitor.run();

        DiagnosticsView view = diagnosticsService.viewedBy(admin.id());
        List<Section> sections = view.sections();
        Section spikes = spikesSection(sections);
        assertThat(spikes.lines()).hasSize(11);
        assertThat(spikes.lines().get(10).action()).isEqualTo("spikes-more");
        assertThat(spikes.lines().get(10).button()).isEqualTo("More");

        // Press More: 12 rows + Fewer button = 13 lines
        assertThat(view.act("spikes-more").isSuccess()).isTrue();
        sections = view.sections();
        spikes = spikesSection(sections);
        assertThat(spikes.lines()).hasSize(13);
        assertThat(spikes.lines().get(12).action()).isEqualTo("spikes-more");
        assertThat(spikes.lines().get(12).button()).isEqualTo("Fewer");

        // Press Fewer: 10 rows + More button = 11 lines
        assertThat(view.act("spikes-more").isSuccess()).isTrue();
        sections = view.sections();
        spikes = spikesSection(sections);
        assertThat(spikes.lines()).hasSize(11);
        assertThat(spikes.lines().get(10).button()).isEqualTo("More");
    }

    @Test
    void sixtySpikesShowFiftyRowsAfterMoreAndTenMoreText() {
        savedSpikes.clear();
        Instant base = Instant.parse("2026-10-18T12:00:00Z");
        for (int i = 0; i < 60; i++) {
            savedSpikes.add(new LagSpike(
                    "default",
                    base.minusSeconds((i + 1L) * 3600),
                    base.minusSeconds((i + 1L) * 3600).plusSeconds(20),
                    20,
                    12.0,
                    90.0,
                    3,
                    100,
                    ""));
        }
        service();
        spikeMonitor.run();

        DiagnosticsView view = diagnosticsService.viewedBy(admin.id());
        List<Section> sections = view.sections();
        Section spikes = spikesSection(sections);
        assertThat(spikes.lines()).hasSize(11);

        assertThat(view.act("spikes-more").isSuccess()).isTrue();
        sections = view.sections();
        spikes = spikesSection(sections);
        assertThat(spikes.lines()).hasSize(51);
        assertThat(spikes.lines().get(50).label()).isEqualTo("More");
        assertThat(spikes.lines().get(50).value()).contains("10 more");
    }

    @Test
    void reportKeepsTenSpikesWithNoButton() {
        savedSpikes.clear();
        Instant base = Instant.parse("2026-10-18T12:00:00Z");
        for (int i = 0; i < 12; i++) {
            savedSpikes.add(new LagSpike(
                    "default",
                    base.minusSeconds((i + 1L) * 3600),
                    base.minusSeconds((i + 1L) * 3600).plusSeconds(20),
                    20,
                    12.0,
                    90.0,
                    3,
                    100,
                    ""));
        }
        service();
        spikeMonitor.run();

        List<Section> sections = diagnosticsService.sections(TestTexts.english());
        Section spikes = spikesSection(sections);
        assertThat(spikes.lines()).hasSize(11);
        assertThat(spikes.lines().get(10).label()).isEqualTo("More");
        assertThat(spikes.lines().get(10).value()).isEqualTo("2 more");
        assertThat(spikes.lines().stream()
                        .anyMatch(
                                line -> line.action() != null && !line.action().isEmpty()))
                .isFalse();
    }

    @Test
    void nonAdminGetsNoSectionsAndRefusedAct() {
        savedSpikes.clear();
        Instant base = Instant.parse("2026-10-18T12:00:00Z");
        for (int i = 0; i < 12; i++) {
            savedSpikes.add(new LagSpike(
                    "default",
                    base.minusSeconds((i + 1L) * 3600),
                    base.minusSeconds((i + 1L) * 3600).plusSeconds(20),
                    20,
                    12.0,
                    90.0,
                    3,
                    100,
                    ""));
        }
        stillAdmin = false;
        service();
        spikeMonitor.run();

        DiagnosticsView view = diagnosticsService.viewedBy(admin.id());
        assertThat(view.sections()).isEmpty();
        assertThat(view.act("spikes-more").isFailure()).isTrue();
    }

    private Section spikesSection(List<Section> sections) {
        return sections.stream()
                .filter(section -> section.title().equals("Lag spikes")
                        || section.title().equals("controlcore.diagnostics.section.spikes"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No lag spikes section found"));
    }
}
