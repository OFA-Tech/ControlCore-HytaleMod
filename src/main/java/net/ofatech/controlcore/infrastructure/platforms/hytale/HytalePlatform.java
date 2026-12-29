package net.ofatech.controlcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.ports.capability.LookRegistrar;
import net.ofatech.controlcore.domain.ports.command.CommandRegistrar;
import net.ofatech.controlcore.domain.ports.config.ActiveProfileStore;
import net.ofatech.controlcore.domain.ports.config.AnnouncementStore;
import net.ofatech.controlcore.domain.ports.config.AutomationRuleStore;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore;
import net.ofatech.controlcore.domain.ports.config.ClaimFile;
import net.ofatech.controlcore.domain.ports.config.CustomKeyBindStore;
import net.ofatech.controlcore.domain.ports.config.FrequencyFile;
import net.ofatech.controlcore.domain.ports.config.KeyBindStore;
import net.ofatech.controlcore.domain.ports.config.KeyGameActionStore;
import net.ofatech.controlcore.domain.ports.config.MaintenanceStore;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.PendingRestoreStore;
import net.ofatech.controlcore.domain.ports.config.ReportWriter;
import net.ofatech.controlcore.domain.ports.config.SaveFiles;
import net.ofatech.controlcore.domain.ports.config.SaveText;
import net.ofatech.controlcore.domain.ports.config.SettingLayers;
import net.ofatech.controlcore.domain.ports.config.SettingPermissionStore;
import net.ofatech.controlcore.domain.ports.config.SettingStore;
import net.ofatech.controlcore.domain.ports.config.SettingsFiles;
import net.ofatech.controlcore.domain.ports.config.SettingsProvider;
import net.ofatech.controlcore.domain.ports.config.ShortcutFile;
import net.ofatech.controlcore.domain.ports.config.SnapshotStore;
import net.ofatech.controlcore.domain.ports.config.SnapshotTemplates;
import net.ofatech.controlcore.domain.ports.config.WaitingText;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.AccessLists;
import net.ofatech.controlcore.domain.ports.game.AvatarPictures;
import net.ofatech.controlcore.domain.ports.game.Bans;
import net.ofatech.controlcore.domain.ports.game.ChatGate;
import net.ofatech.controlcore.domain.ports.game.CommandPermissions;
import net.ofatech.controlcore.domain.ports.game.CommandRunner;
import net.ofatech.controlcore.domain.ports.game.DeathGate;
import net.ofatech.controlcore.domain.ports.game.EmptyHandInput;
import net.ofatech.controlcore.domain.ports.game.HudDisplay;
import net.ofatech.controlcore.domain.ports.game.InputProbe;
import net.ofatech.controlcore.domain.ports.game.JoinGate;
import net.ofatech.controlcore.domain.ports.game.KeyCapture;
import net.ofatech.controlcore.domain.ports.game.LandGate;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.game.OverlayDisplay;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.game.PlayerInput;
import net.ofatech.controlcore.domain.ports.game.PlayerTuning;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.game.ServerBackups;
import net.ofatech.controlcore.domain.ports.game.ServerConfiguration;
import net.ofatech.controlcore.domain.ports.game.ServerControl;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.ports.game.Warps;
import net.ofatech.controlcore.domain.ports.game.WorldBlocks;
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
import net.ofatech.controlcore.infrastructure.i18n.BundledTranslations;
import net.ofatech.controlcore.infrastructure.persistence.DeathRuleConfiguration;
import net.ofatech.controlcore.infrastructure.persistence.DeathRuleRows;
import net.ofatech.controlcore.infrastructure.persistence.DiskSaveFiles;
import net.ofatech.controlcore.infrastructure.persistence.FileReportWriter;
import net.ofatech.controlcore.infrastructure.persistence.GsonClaimFile;
import net.ofatech.controlcore.infrastructure.persistence.GsonFrequencyFile;
import net.ofatech.controlcore.infrastructure.persistence.GsonSaveText;
import net.ofatech.controlcore.infrastructure.persistence.GsonShortcutFile;
import net.ofatech.controlcore.infrastructure.persistence.GsonWaitingText;
import net.ofatech.controlcore.infrastructure.persistence.JsonActiveProfileStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonAnnouncementStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonAutomationRuleStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonCustomKeyBindStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonKeyBindStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonKeyGameActionStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonLagSpikeStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonLinesChangeLog;
import net.ofatech.controlcore.infrastructure.persistence.JsonMaintenanceStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonPendingRestoreStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonPlayerDataStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingLayers;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingPermissionStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingsFiles;
import net.ofatech.controlcore.infrastructure.persistence.JsonSlowdownStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonSnapshotStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonSnapshotTemplates;
import net.ofatech.controlcore.infrastructure.persistence.OwnFile;
import net.ofatech.controlcore.infrastructure.persistence.SafeFile;
import net.ofatech.controlcore.infrastructure.persistence.SplitAutomationRuleStore;
import net.ofatech.controlcore.infrastructure.platforms.hytale.avatar.HytaleAvatarPictures;
import net.ofatech.controlcore.infrastructure.platforms.hytale.blocks.HytaleWorldBlocks;
import net.ofatech.controlcore.infrastructure.platforms.hytale.command.HytaleCommandRegistrar;
import net.ofatech.controlcore.infrastructure.platforms.hytale.config.HytaleSettingsProvider;
import net.ofatech.controlcore.infrastructure.platforms.hytale.event.HytaleChatGate;
import net.ofatech.controlcore.infrastructure.platforms.hytale.event.HytaleDeathGate;
import net.ofatech.controlcore.infrastructure.platforms.hytale.event.HytaleGameEvents;
import net.ofatech.controlcore.infrastructure.platforms.hytale.event.HytaleJoinGate;
import net.ofatech.controlcore.infrastructure.platforms.hytale.event.HytaleLandGate;
import net.ofatech.controlcore.infrastructure.platforms.hytale.i18n.HytaleTranslations;
import net.ofatech.controlcore.infrastructure.platforms.hytale.input.HytaleCommandRunner;
import net.ofatech.controlcore.infrastructure.platforms.hytale.input.HytaleEmptyHandInput;
import net.ofatech.controlcore.infrastructure.platforms.hytale.input.HytaleInputProbe;
import net.ofatech.controlcore.infrastructure.platforms.hytale.input.HytaleKeyCapture;
import net.ofatech.controlcore.infrastructure.platforms.hytale.input.HytalePlayerInput;
import net.ofatech.controlcore.infrastructure.platforms.hytale.input.InboundPacketHooks;
import net.ofatech.controlcore.infrastructure.platforms.hytale.log.HytaleLog;
import net.ofatech.controlcore.infrastructure.platforms.hytale.mods.HytaleModCatalog;
import net.ofatech.controlcore.infrastructure.platforms.hytale.mods.HytaleModLookup;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytaleAccessLists;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytaleCommandPermissions;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytaleHudDisplay;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytaleMessenger;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytaleOverlayDisplay;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytalePermissions;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytalePlayerAdmin;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytalePlayerContext;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytalePlayerTuning;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytalePlayers;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytaleSpawns;
import net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytaleWarps;
import net.ofatech.controlcore.infrastructure.platforms.hytale.server.HytaleBans;
import net.ofatech.controlcore.infrastructure.platforms.hytale.server.HytaleServerBackups;
import net.ofatech.controlcore.infrastructure.platforms.hytale.server.HytaleServerConfiguration;
import net.ofatech.controlcore.infrastructure.platforms.hytale.server.HytaleServerControl;
import net.ofatech.controlcore.infrastructure.platforms.hytale.server.HytaleServerHealth;
import net.ofatech.controlcore.infrastructure.platforms.hytale.server.HytaleWorlds;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.HytaleControlPanelView;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.HytaleLooks;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.LookAssets;
import net.ofatech.controlcore.infrastructure.platforms.hytale.world.HytaleScheduler;
import net.ofatech.controlcore.infrastructure.system.SystemClock;

public final class HytalePlatform implements Platform {

    private final JavaPlugin plugin;

    public HytalePlatform(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "Hytale";
    }

    @Override
    public void bind(PortBinder binder) {
        HytaleLog log = new HytaleLog(plugin.getLogger());
        HytaleLooks looks = new HytaleLooks(LookAssets::register);
        binder.bind(LookRegistrar.class, looks);
        HytalePlayers players = new HytalePlayers();
        List<OwnFile> ownFiles = new ArrayList<>();
        binder.bind(SaveFiles.class, new DiskSaveFiles(log));
        binder.bind(SaveText.class, new GsonSaveText());
        binder.bind(WaitingText.class, new GsonWaitingText());
        binder.bind(
                ShortcutFile.class,
                new GsonShortcutFile(plugin.getDataDirectory().resolve("shortcuts.json")));
        binder.bind(ClaimFile.class, new GsonClaimFile(plugin.getDataDirectory().resolve("claims.json")));
        binder.bind(
                FrequencyFile.class,
                new GsonFrequencyFile(plugin.getDataDirectory().resolve("frequencies.json")));
        binder.bind(OwnFiles.class, new OwnFiles() {
            @Override
            public List<Problem> problems() {
                return ownFiles.stream()
                        .flatMap(file -> file.problem().stream())
                        .toList();
            }

            @Override
            public List<Path> unsaved() {
                return SafeFile.unsaved();
            }
        });
        binder.bind(Log.class, log);
        binder.bind(RecentProblems.class, log);
        binder.bind(ServerHealth.class, new HytaleServerHealth());
        binder.bind(
                ReportWriter.class,
                new FileReportWriter(
                        plugin.getDataDirectory().resolve("diagnostics"),
                        "mods/" + plugin.getDataDirectory().getFileName() + "/diagnostics",
                        log));
        binder.bind(Clock.class, new SystemClock());
        binder.bind(
                SettingsFiles.class,
                new JsonSettingsFiles(
                        plugin.getDataDirectory(), HytaleSettingsProvider.keys(), HytaleSettingsProvider::reads));
        binder.bind(SettingsProvider.class, new HytaleSettingsProvider(plugin.getDataDirectory(), log));
        binder.bind(Players.class, players);
        binder.bind(Messenger.class, new HytaleMessenger());
        binder.bind(Permissions.class, new HytalePermissions(plugin.getBasePermission()));
        binder.bind(Translations.class, new HytaleTranslations(new BundledTranslations()));
        binder.bind(Scheduler.class, new HytaleScheduler(plugin.getTaskRegistry(), log));
        binder.bind(
                PlayerData.class,
                own(ownFiles, new JsonPlayerDataStore(plugin.getDataDirectory().resolve("players.json"), log)));
        binder.bind(
                SettingStore.class,
                own(ownFiles, new JsonSettingStore(plugin.getDataDirectory().resolve("SettingValues.json"), log)));
        binder.bind(
                SettingLayers.class,
                own(ownFiles, new JsonSettingLayers(plugin.getDataDirectory().resolve("SettingLayers.json"), log)));
        binder.bind(
                CommandRegistrar.class,
                new HytaleCommandRegistrar(plugin.getCommandRegistry(), plugin.getBasePermission(), log));
        binder.bind(
                net.ofatech.controlcore.domain.ports.command.AliasRegistrar.class,
                new net.ofatech.controlcore.infrastructure.platforms.hytale.command.HytaleAliasRegistrar(
                        plugin.getCommandRegistry()));
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.AliasFile.class,
                new net.ofatech.controlcore.infrastructure.persistence.GsonAliasFile(
                        plugin.getDataDirectory().resolve("aliases.json")));
        binder.bind(ModLookup.class, new HytaleModLookup());
        HytaleServerConfiguration serverConfiguration = new HytaleServerConfiguration(log);
        SettingStore worldSettings =
                own(ownFiles, new JsonSettingStore(plugin.getDataDirectory().resolve("WorldSettings.json"), log));
        DeathRuleRows deathRules = new DeathRuleRows(worldSettings, log);
        binder.bind(ServerConfiguration.class, new DeathRuleConfiguration(serverConfiguration, deathRules));
        binder.bind(Worlds.class, new HytaleWorlds(worldSettings, deathRules, log));
        binder.bind(PlayerTuning.class, new HytalePlayerTuning(log));
        HytalePlayerAdmin playerAdmin = new HytalePlayerAdmin(log);
        binder.bind(PlayerAdmin.class, playerAdmin);
        binder.bind(Warps.class, new HytaleWarps(playerAdmin, log));
        binder.bind(Spawns.class, new HytaleSpawns(playerAdmin, log));
        binder.bind(
                net.ofatech.controlcore.domain.ports.game.WorldTimes.class,
                new net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytaleWorldTimes(log));
        binder.bind(
                net.ofatech.controlcore.domain.ports.game.WorldWeathers.class,
                new net.ofatech.controlcore.infrastructure.platforms.hytale.player.HytaleWorldWeathers(log));
        binder.bind(CommandPermissions.class, new HytaleCommandPermissions());
        binder.bind(AccessLists.class, new HytaleAccessLists());
        binder.bind(ChatGate.class, new HytaleChatGate(plugin.getEventRegistry(), log));
        binder.bind(DeathGate.class, new HytaleDeathGate(plugin.getEntityStoreRegistry(), log));
        binder.bind(LandGate.class, new HytaleLandGate(plugin.getEntityStoreRegistry(), log));
        binder.bind(WorldBlocks.class, new HytaleWorldBlocks());
        binder.bind(JoinGate.class, new HytaleJoinGate(plugin.getEventRegistry(), log));
        binder.bind(ServerBackups.class, new HytaleServerBackups());
        binder.bind(ServerControl.class, new HytaleServerControl(plugin.getEventRegistry(), log));
        binder.bind(Bans.class, new HytaleBans(log));
        binder.bind(
                ModCatalog.class,
                new HytaleModCatalog(
                        serverConfiguration,
                        log,
                        // Its own scheduler: a reading that waits for an unload must not hold up other timed work.
                        new HytaleScheduler(plugin.getTaskRegistry(), log),
                        plugin.getEventRegistry()));
        binder.bind(ControlPanelView.class, new HytaleControlPanelView(log, looks));
        binder.bind(HudDisplay.class, new HytaleHudDisplay(log));
        binder.bind(OverlayDisplay.class, new HytaleOverlayDisplay(log, looks));
        binder.bind(PlayerContext.class, new HytalePlayerContext(plugin.getEntityStoreRegistry()));
        InboundPacketHooks inboundHooks = new InboundPacketHooks(log);
        binder.bind(
                net.ofatech.controlcore.domain.ports.game.CommandGate.class,
                new net.ofatech.controlcore.infrastructure.platforms.hytale.input.HytaleCommandGate(inboundHooks));
        binder.bind(
                net.ofatech.controlcore.domain.ports.game.CommandPaths.class,
                new net.ofatech.controlcore.infrastructure.platforms.hytale.input.HytaleCommandPaths());
        HytaleInputProbe inputProbe = new HytaleInputProbe(log, inboundHooks, looks);
        binder.bind(InputProbe.class, inputProbe);
        binder.bind(KeyCapture.class, new HytaleKeyCapture(log, looks));
        binder.bind(PlayerInput.class, new HytalePlayerInput(log, inboundHooks, inputProbe::holdEnded));
        binder.bind(AvatarPictures.class, new HytaleAvatarPictures());
        binder.bind(
                net.ofatech.controlcore.domain.ports.game.RecolourPictures.class,
                new net.ofatech.controlcore.infrastructure.platforms.hytale.recolour.HytaleRecolourPictures(
                        LookAssets::read,
                        LookAssets::hytales,
                        LookAssets::add,
                        plugin.getDataDirectory().resolve("recolour"),
                        log));
        binder.bind(
                EmptyHandInput.class,
                new HytaleEmptyHandInput(plugin.getIdentifier().toString(), plugin.getEntityStoreRegistry(), log));
        binder.bind(CommandRunner.class, new HytaleCommandRunner(log));
        binder.bind(
                KeyBindStore.class,
                own(ownFiles, new JsonKeyBindStore(plugin.getDataDirectory().resolve("KeyBinds.json"), log)));
        binder.bind(
                CustomKeyBindStore.class,
                own(
                        ownFiles,
                        new JsonCustomKeyBindStore(plugin.getDataDirectory().resolve("CustomKeyBinds.json"), log)));
        binder.bind(
                KeyGameActionStore.class,
                own(
                        ownFiles,
                        new JsonKeyGameActionStore(plugin.getDataDirectory().resolve("KeyGameActions.json"), log)));
        JsonAutomationRuleStore automationStore = own(
                ownFiles, new JsonAutomationRuleStore(plugin.getDataDirectory().resolve("AutomationRules.json"), log));
        JsonAutomationRuleStore automationEventStore = own(
                ownFiles,
                new JsonAutomationRuleStore(plugin.getDataDirectory().resolve("AutomationEventRules.json"), log));
        binder.bind(
                AutomationRuleStore.class, new SplitAutomationRuleStore(automationStore, automationEventStore, log));
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.SlowdownStore.class,
                own(ownFiles, new JsonSlowdownStore(plugin.getDataDirectory().resolve("Slowdown.json"), log)));
        binder.bind(
                LagSpikeStore.class,
                own(ownFiles, new JsonLagSpikeStore(plugin.getDataDirectory().resolve("LagSpikes.json"), log)));
        binder.bind(
                net.ofatech.controlcore.domain.ports.config.ModerationStore.class,
                own(
                        ownFiles,
                        new net.ofatech.controlcore.infrastructure.persistence.JsonModerationStore(
                                plugin.getDataDirectory().resolve("Moderation.json"), log)));
        binder.bind(
                net.ofatech.controlcore.domain.ports.game.LoadControl.class,
                new net.ofatech.controlcore.infrastructure.platforms.hytale.server.HytaleLoadControl());
        binder.bind(
                MaintenanceStore.class,
                own(ownFiles, new JsonMaintenanceStore(plugin.getDataDirectory().resolve("Maintenance.json"), log)));
        binder.bind(
                PendingRestoreStore.class,
                own(
                        ownFiles,
                        new JsonPendingRestoreStore(
                                plugin.getDataDirectory().resolve("PendingRestore.json"),
                                plugin.getDataDirectory().resolve("pending-restore"),
                                log)));
        binder.bind(
                AnnouncementStore.class,
                own(
                        ownFiles,
                        new JsonAnnouncementStore(plugin.getDataDirectory().resolve("Announcements.json"), log)));
        binder.bind(
                ActiveProfileStore.class,
                own(
                        ownFiles,
                        new JsonActiveProfileStore(plugin.getDataDirectory().resolve("ActiveProfile.json"), log)));
        binder.bind(
                SnapshotStore.class,
                new JsonSnapshotStore(plugin.getDataDirectory().resolve("snapshots"), log));
        binder.bind(SnapshotTemplates.class, new JsonSnapshotTemplates(plugin.getDataDirectory(), log));
        binder.bind(
                ChangeLogStore.class,
                new JsonLinesChangeLog(plugin.getDataDirectory().resolve("history"), log));
        binder.bind(
                SettingPermissionStore.class,
                own(
                        ownFiles,
                        new JsonSettingPermissionStore(
                                plugin.getDataDirectory().resolve("SettingPermissions.json"), log)));
    }

    private static <T extends OwnFile> T own(List<OwnFile> files, T store) {
        files.add(store);
        return store;
    }

    @Override
    public void connect(EventPublisher publisher) {
        new HytaleGameEvents(plugin.getEventRegistry(), plugin.getEntityStoreRegistry(), publisher).register();
    }
}
