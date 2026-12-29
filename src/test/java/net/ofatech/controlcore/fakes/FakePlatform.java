package net.ofatech.controlcore.fakes;

import java.lang.management.ManagementFactory;
import java.lang.management.MonitorInfo;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.ServerSettings;
import net.ofatech.controlcore.domain.model.hud.HudPart;
import net.ofatech.controlcore.domain.model.keys.KeySignal;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.ports.command.CommandRegistrar;
import net.ofatech.controlcore.domain.ports.config.ActiveProfileStore;
import net.ofatech.controlcore.domain.ports.config.AutomationRuleStore;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore;
import net.ofatech.controlcore.domain.ports.config.CustomKeyBindStore;
import net.ofatech.controlcore.domain.ports.config.KeyBindStore;
import net.ofatech.controlcore.domain.ports.config.KeyGameActionStore;
import net.ofatech.controlcore.domain.ports.config.ReportWriter;
import net.ofatech.controlcore.domain.ports.config.SettingLayers;
import net.ofatech.controlcore.domain.ports.config.SettingPermissionStore;
import net.ofatech.controlcore.domain.ports.config.SettingStore;
import net.ofatech.controlcore.domain.ports.config.SettingsProvider;
import net.ofatech.controlcore.domain.ports.config.SnapshotStore;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.Bans;
import net.ofatech.controlcore.domain.ports.game.CommandRunner;
import net.ofatech.controlcore.domain.ports.game.EmptyHandInput;
import net.ofatech.controlcore.domain.ports.game.HudDisplay;
import net.ofatech.controlcore.domain.ports.game.InputProbe;
import net.ofatech.controlcore.domain.ports.game.KeyCapture;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.game.PlayerInput;
import net.ofatech.controlcore.domain.ports.game.PlayerTuning;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.game.ServerConfiguration;
import net.ofatech.controlcore.domain.ports.game.Worlds;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.ports.mods.ModLookup;
import net.ofatech.controlcore.domain.ports.platform.Platform;
import net.ofatech.controlcore.domain.ports.platform.PortBinder;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.LagSpikeStore;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.ports.system.RecentProblems;
import net.ofatech.controlcore.domain.ports.system.ServerHealth;
import net.ofatech.controlcore.domain.ports.system.Translations;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.infrastructure.i18n.BundledTranslations;
import net.ofatech.controlcore.infrastructure.persistence.DeathRuleConfiguration;

public final class FakePlatform implements Platform {

    public final List<String> locksHeldInListeners = new CopyOnWriteArrayList<>();
    public final RecordingLog log = new RecordingLog();
    public final Set<PlayerId> contextOverflows = ConcurrentHashMap.newKeySet();
    public final Set<PlayerId> hudOverflows = ConcurrentHashMap.newKeySet();
    public volatile CountDownLatch hudHold;
    public final CountDownLatch hudEntered = new CountDownLatch(1);
    public final FakeClock clock = new FakeClock();
    public final FakeSettings settings = new FakeSettings();
    public java.nio.file.Path settingsDirectory = java.nio.file.Path.of("build/no-settings-files");
    public final FakePlayers players = new FakePlayers();
    public java.util.function.Consumer<net.ofatech.controlcore.domain.ports.config.SettingsFiles.File>
            beforeSettingsRead = file -> {};
    public final List<net.ofatech.controlcore.domain.ports.config.OwnFiles.Problem> ownFileProblems =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    public final List<Path> unsavedFiles = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Also report the real failed writes under this folder. The list behind them is shared by all tests. */
    public Path diskFolder;

    public final BundledTranslations translations = new BundledTranslations();
    public volatile java.util.function.Consumer<String> onTranslationLookup = key -> {};
    public final FakeMessenger messenger = new FakeMessenger();
    public final FakePlayerData playerData = new FakePlayerData();
    public final CountingSaveText saveText =
            new CountingSaveText(new net.ofatech.controlcore.infrastructure.persistence.GsonSaveText());
    public final FakeSettingStore settingStore = new FakeSettingStore();
    public final FakeSettingLayers settingLayers = new FakeSettingLayers();
    public final FakeScheduler scheduler = new FakeScheduler();
    public final FakeCommandRegistrar commands = new FakeCommandRegistrar();
    public final FakeModLookup mods = new FakeModLookup();
    public final RecordingControlPanelView controlPanel = new RecordingControlPanelView();
    public final FakeLookRegistrar looks = new FakeLookRegistrar();
    public final FakePlayerInput input = new FakePlayerInput();
    public final FakeKeyCapture keyCapture = new FakeKeyCapture();
    public final RecordingCommandRunner commandRunner = new RecordingCommandRunner();
    public final FakeKeyBindStore keyBinds = new FakeKeyBindStore();
    public final FakeCustomKeyBindStore customKeyBinds = new FakeCustomKeyBindStore();
    public final FakeKeyGameActionStore keyGameActions = new FakeKeyGameActionStore();
    public final FakeActiveProfileStore activeProfile = new FakeActiveProfileStore();
    public final FakeAutomationRuleStore automationRules = new FakeAutomationRuleStore();
    public final FakeServerHealth health = new FakeServerHealth();
    public FakeLoadControl load = new FakeLoadControl();
    public FakeSlowdownStore slowdown = new FakeSlowdownStore();
    /** Set it before setup to use a real file instead of {@link #slowdown}. */
    public net.ofatech.controlcore.domain.ports.config.SlowdownStore slowdownFile;

    public final FakeModerationStore moderation = new FakeModerationStore();

    public volatile boolean hudBroken;
    /** The world takes no task: nothing is shown and the answer is no. */
    public volatile boolean hudRefuses;
    /** Answers wait in {@link #hudAnswers} until a test gives them. */
    public volatile boolean hudLater;

    public final List<CompletableFuture<Boolean>> hudAnswers = new CopyOnWriteArrayList<>();
    public final List<Set<HudPart>> hudShown = new CopyOnWriteArrayList<>();
    public final FakeOverlayDisplay overlay = new FakeOverlayDisplay();
    public final FakePlayerAdmin admin = new FakePlayerAdmin();
    public final FakeWarps warps = new FakeWarps();
    public final FakeSpawns spawns = new FakeSpawns();
    public final FakeWorldTimes times = new FakeWorldTimes();
    public final FakeWorldWeathers weathers = new FakeWorldWeathers();
    public final FakeCommandPermissions commandPermissions = new FakeCommandPermissions();
    public final FakeAccessLists access = new FakeAccessLists();
    public final FakeChatGate chat = new FakeChatGate();
    public final FakeDeathGate deaths = new FakeDeathGate();
    public final FakeLandGate land = new FakeLandGate();
    public final FakeCommandPaths commandPaths = new FakeCommandPaths();
    public final FakeAliasRegistrar aliases = new FakeAliasRegistrar();
    public final java.nio.file.Path aliasFile =
            java.nio.file.Path.of("build", "tmp", "aliases", java.util.UUID.randomUUID() + ".json");
    public final FakeCommandGate commandGate = new FakeCommandGate(players, commandPaths);
    public final FakeWorldBlocks blocks = new FakeWorldBlocks();
    public final FakeJoinGate joins = new FakeJoinGate();
    public final FakeMaintenanceStore maintenance = new FakeMaintenanceStore();
    public final FakeAnnouncementStore announcements = new FakeAnnouncementStore();
    public final FakeServerBackups backups = new FakeServerBackups();
    public final FakeServerControl control = new FakeServerControl();
    public final FakePendingRestoreStore pendingRestore = new FakePendingRestoreStore();
    public final java.util.Map<PlayerId, net.ofatech.controlcore.domain.ports.game.PlayerContext.Context> context =
            new java.util.concurrent.ConcurrentHashMap<>();
    public final java.util.Set<PlayerId> contextClosing = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public final FakeReportWriter reports = new FakeReportWriter();
    public final List<RecentProblems.Problem> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
    public final FakeLagSpikeStore lagSpikeStore = new FakeLagSpikeStore();
    public final FakeSettingPermissionStore settingPermissions = new FakeSettingPermissionStore();
    public final FakeChangeLogStore changeLog = new FakeChangeLogStore();
    public final FakeSnapshotStore snapshots = new FakeSnapshotStore();
    /** Exports and imports are real files; each platform has its own folder under build. */
    public final java.nio.file.Path templates = java.nio.file.Path.of(
            "build", "test-templates", java.util.UUID.randomUUID().toString());

    public final FakeWorlds worlds = new FakeWorlds().add("default");
    public final FakePlayerTuning tuning = new FakePlayerTuning();
    public final FakeBans bans = new FakeBans();
    public final FakeAvatarPictures avatarPictures = new FakeAvatarPictures();
    public final FakeRecolourPictures recolourPictures = new FakeRecolourPictures();
    public volatile Boolean emptyHandKeys;
    public volatile BiPredicate<PlayerId, KeySignal> charges;
    public InputProbe probe;

    public final FakeModCatalog modCatalog = new FakeModCatalog();
    public final java.nio.file.Path shortcutFile =
            java.nio.file.Path.of("build", "tmp", "shortcuts", java.util.UUID.randomUUID() + ".json");
    /** Names of save files another program holds open. */
    public final Set<String> lockedFiles = ConcurrentHashMap.newKeySet();

    public java.nio.file.Path claimFile =
            java.nio.file.Path.of("build", "tmp", "claims", java.util.UUID.randomUUID() + ".json");
    public java.nio.file.Path frequencyFile =
            java.nio.file.Path.of("build", "tmp", "frequencies", java.util.UUID.randomUUID() + ".json");
    public final Map<PlayerId, Set<HudPart>> hiddenHud = new ConcurrentHashMap<>();
    /** Any one of these opens the Players page, so a test of somebody with no rights at all must deny them too. */
    public static final List<String> PLAYER_ACTION_NODES = List.of(
            "players.kick",
            "players.gamemode",
            "players.teleport",
            "players.whitelist",
            "players.mute",
            "players.freeze",
            "players.warn",
            "players.reports");

    public static List<String> andActionNodes(List<String> nodes) {
        List<String> all = new java.util.ArrayList<>(nodes);
        all.addAll(PLAYER_ACTION_NODES);
        return all;
    }

    public final Set<String> deniedNodes = ConcurrentHashMap.newKeySet();
    public final java.util.Map<PlayerId, java.util.List<String>> deniedNodesFor = new ConcurrentHashMap<>();
    public final Set<PlayerId> probing = ConcurrentHashMap.newKeySet();
    public volatile boolean permissionsFail;

    public final FakeServerConfiguration serverConfig = new FakeServerConfiguration(
            new ServerSettings("Test Server", "Welcome", false, 10, 5, java.time.Duration.ofMinutes(10)));
    public EventPublisher connectedPublisher;

    public FakePlatform() {
        admin.onKick = () -> noteLocks("kick");
        bans.onBan = () -> noteLocks("ban");
    }

    /** Hytale tells every mod of a kicked or banned player before the call returns, so no lock may be held then. */
    public void noteLocks(String what) {
        MonitorInfo[] held = ManagementFactory.getThreadMXBean()
                .getThreadInfo(new long[] {Thread.currentThread().threadId()}, true, false)[0]
                .getLockedMonitors();
        for (MonitorInfo lock : held) {
            if (lock.getClassName().startsWith("net.ofatech.controlcore.")) {
                locksHeldInListeners.add(what + " in " + lock.getLockedStackFrame());
            }
        }
    }

    @Override
    public String name() {
        return "Fake";
    }

    @Override
    public void bind(PortBinder binder) {
        binder.bind(Log.class, log);
        binder.bind(RecentProblems.class, () -> problems);
        binder.bind(ServerHealth.class, health);
        binder.bind(net.ofatech.controlcore.domain.ports.game.LoadControl.class, load);
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.SlowdownStore.class,
                slowdownFile != null ? slowdownFile : slowdown);
        binder.bind(net.ofatech.controlcore.domain.ports.config.ModerationStore.class, moderation);
        binder.bind(ReportWriter.class, reports);
        binder.bind(Clock.class, clock);
        binder.bind(SettingsProvider.class, settings);
        binder.bind(net.ofatech.controlcore.domain.ports.config.SettingsFiles.class, watchedSettingsFiles());
        binder.bind(Players.class, players);
        binder.bind(Translations.class, (language, key) -> {
            onTranslationLookup.accept(language + "/" + key);
            return translations.lookup(language, key);
        });
        binder.bind(Messenger.class, messenger);
        binder.bind(Permissions.class, (player, node) -> {
            if (permissionsFail) {
                throw new IllegalStateException("permissions are down");
            }
            return !deniedNodes.contains(node)
                    && !deniedNodesFor.getOrDefault(player, java.util.List.of()).contains(node);
        });
        binder.bind(PlayerData.class, playerData);
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.SaveFiles.class,
                new LockableSaveFiles(
                        new net.ofatech.controlcore.infrastructure.persistence.DiskSaveFiles(log), lockedFiles));
        binder.bind(net.ofatech.controlcore.domain.ports.config.SaveText.class, saveText);
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.WaitingText.class,
                new net.ofatech.controlcore.infrastructure.persistence.GsonWaitingText());
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.ShortcutFile.class,
                new net.ofatech.controlcore.infrastructure.persistence.GsonShortcutFile(shortcutFile));
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.ClaimFile.class,
                new net.ofatech.controlcore.infrastructure.persistence.GsonClaimFile(claimFile));
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.FrequencyFile.class,
                new net.ofatech.controlcore.infrastructure.persistence.GsonFrequencyFile(frequencyFile));
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.OwnFiles.class,
                new net.ofatech.controlcore.domain.ports.config.OwnFiles() {
                    @Override
                    public List<Problem> problems() {
                        return List.copyOf(ownFileProblems);
                    }

                    @Override
                    public List<Path> unsaved() {
                        return java.util.stream.Stream.concat(
                                        unsavedFiles.stream(),
                                        net.ofatech.controlcore.infrastructure.persistence.SafeFile.unsaved().stream()
                                                .filter(file -> diskFolder != null && file.startsWith(diskFolder)))
                                .toList();
                    }
                });
        binder.bind(SettingStore.class, settingStore);
        binder.bind(SettingLayers.class, settingLayers);
        binder.bind(LagSpikeStore.class, lagSpikeStore);
        binder.bind(Scheduler.class, scheduler);
        binder.bind(CommandRegistrar.class, commands);
        binder.bind(net.ofatech.controlcore.domain.ports.command.AliasRegistrar.class, aliases);
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.AliasFile.class,
                new net.ofatech.controlcore.infrastructure.persistence.GsonAliasFile(aliasFile));
        binder.bind(ModLookup.class, mods);
        binder.bind(ModCatalog.class, modCatalog);
        binder.bind(ServerConfiguration.class, new DeathRuleConfiguration(serverConfig, worlds.deathRules));
        binder.bind(ControlPanelView.class, controlPanel);
        binder.bind(net.ofatech.controlcore.domain.ports.capability.LookRegistrar.class, looks);
        binder.bind(PlayerInput.class, input);
        binder.bind(CommandRunner.class, commandRunner);
        binder.bind(KeyBindStore.class, keyBinds);
        binder.bind(CustomKeyBindStore.class, customKeyBinds);
        binder.bind(KeyGameActionStore.class, keyGameActions);
        binder.bind(SettingPermissionStore.class, settingPermissions);
        binder.bind(ChangeLogStore.class, changeLog);
        binder.bind(SnapshotStore.class, snapshots);
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.SnapshotTemplates.class,
                new net.ofatech.controlcore.infrastructure.persistence.JsonSnapshotTemplates(templates, log));
        binder.bind(ActiveProfileStore.class, activeProfile);
        binder.bind(AutomationRuleStore.class, automationRules);
        binder.bind(Worlds.class, worlds);
        binder.bind(PlayerTuning.class, tuning);
        binder.bind(Bans.class, bans);
        binder.bind(net.ofatech.controlcore.domain.ports.game.AvatarPictures.class, avatarPictures);
        binder.bind(net.ofatech.controlcore.domain.ports.game.RecolourPictures.class, recolourPictures);
        binder.bind(EmptyHandInput.class, new EmptyHandInput() {
            @Override
            public void reportAllKeys(boolean on) {
                emptyHandKeys = on;
            }

            @Override
            public void chargeWhen(BiPredicate<PlayerId, KeySignal> when) {
                charges = when;
            }
        });
        binder.bind(HudDisplay.class, (player, hide, show) -> {
            if (hudOverflows.contains(player)) {
                throw new StackOverflowError("hud");
            }
            CountDownLatch hold = hudHold;
            if (hold != null) {
                hudHold = null;
                hudEntered.countDown();
                await(hold);
            }
            if (hudBroken) {
                throw new IllegalStateException("Cannot update the HUD");
            }
            if (hudRefuses) {
                return CompletableFuture.completedFuture(false);
            }
            hudShown.add(Set.copyOf(show));
            var hidden = hiddenHud.computeIfAbsent(player, key -> EnumSet.noneOf(HudPart.class));
            hidden.removeAll(show);
            hidden.addAll(hide);
            if (hudLater) {
                CompletableFuture<Boolean> answer = new CompletableFuture<>();
                hudAnswers.add(answer);
                return answer;
            }
            return CompletableFuture.completedFuture(true);
        });
        binder.bind(net.ofatech.controlcore.domain.ports.game.OverlayDisplay.class, overlay);
        binder.bind(net.ofatech.controlcore.domain.ports.game.PlayerAdmin.class, admin);
        binder.bind(net.ofatech.controlcore.domain.ports.game.Warps.class, warps);
        binder.bind(net.ofatech.controlcore.domain.ports.game.Spawns.class, spawns);
        binder.bind(net.ofatech.controlcore.domain.ports.game.WorldTimes.class, times);
        binder.bind(net.ofatech.controlcore.domain.ports.game.WorldWeathers.class, weathers);
        binder.bind(net.ofatech.controlcore.domain.ports.game.CommandPermissions.class, commandPermissions);
        binder.bind(net.ofatech.controlcore.domain.ports.game.AccessLists.class, access);
        binder.bind(net.ofatech.controlcore.domain.ports.game.ChatGate.class, chat);
        binder.bind(net.ofatech.controlcore.domain.ports.game.DeathGate.class, deaths);
        binder.bind(net.ofatech.controlcore.domain.ports.game.LandGate.class, land);
        binder.bind(net.ofatech.controlcore.domain.ports.game.CommandGate.class, commandGate);
        binder.bind(net.ofatech.controlcore.domain.ports.game.CommandPaths.class, commandPaths);
        binder.bind(net.ofatech.controlcore.domain.ports.game.WorldBlocks.class, blocks);
        binder.bind(net.ofatech.controlcore.domain.ports.game.JoinGate.class, joins);
        binder.bind(net.ofatech.controlcore.domain.ports.config.MaintenanceStore.class, maintenance);
        binder.bind(net.ofatech.controlcore.domain.ports.config.AnnouncementStore.class, announcements);
        binder.bind(net.ofatech.controlcore.domain.ports.game.ServerBackups.class, backups);
        binder.bind(net.ofatech.controlcore.domain.ports.game.ServerControl.class, control);
        binder.bind(net.ofatech.controlcore.domain.ports.config.PendingRestoreStore.class, pendingRestore);
        binder.bind(net.ofatech.controlcore.domain.ports.game.PlayerContext.class, player -> {
            if (contextOverflows.contains(player)) {
                throw new StackOverflowError("context");
            }
            if (contextClosing.contains(player)) {
                throw new IllegalStateException("World thread is not accepting tasks");
            }
            return context.getOrDefault(
                    player, net.ofatech.controlcore.domain.ports.game.PlayerContext.Context.UNKNOWN);
        });
        binder.bind(KeyCapture.class, keyCapture);
        binder.bind(
                InputProbe.class,
                probe = new InputProbe() {
                    @Override
                    public boolean toggle(PlayerId player) {
                        return probing.add(player) || !probing.remove(player);
                    }

                    @Override
                    public boolean isOn(PlayerId player) {
                        return probing.contains(player);
                    }

                    @Override
                    public Result<Void> openKeyTest(PlayerId player, String target) {
                        return Result.success();
                    }
                });
    }

    @Override
    public void connect(EventPublisher publisher) {
        connectedPublisher = publisher;
        ((ControlCoreEvents) publisher)
                .subscribe(
                        DomainEvent.class, event -> noteLocks(event.getClass().getSimpleName()));
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private net.ofatech.controlcore.domain.ports.config.SettingsFiles watchedSettingsFiles() {
        var real = new net.ofatech.controlcore.infrastructure.persistence.JsonSettingsFiles(
                settingsDirectory,
                java.util.Map.of(
                        "ControlPanelEnabled", net.ofatech.controlcore.domain.model.settings.SettingType.bool()),
                net.ofatech.controlcore.infrastructure.platforms.hytale.config.HytaleSettingsProvider::reads);
        return (net.ofatech.controlcore.domain.ports.config.SettingsFiles) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {net.ofatech.controlcore.domain.ports.config.SettingsFiles.class},
                (proxy, method, args) -> {
                    if (args != null) {
                        beforeSettingsRead.accept(
                                (net.ofatech.controlcore.domain.ports.config.SettingsFiles.File) args[0]);
                    }
                    return method.invoke(real, args);
                });
    }
}
