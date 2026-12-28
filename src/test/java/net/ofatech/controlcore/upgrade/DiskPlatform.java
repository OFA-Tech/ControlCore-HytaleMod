package net.ofatech.controlcore.upgrade;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import net.ofatech.controlcore.domain.ports.config.ActiveProfileStore;
import net.ofatech.controlcore.domain.ports.config.AnnouncementStore;
import net.ofatech.controlcore.domain.ports.config.AutomationRuleStore;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore;
import net.ofatech.controlcore.domain.ports.config.CustomKeyBindStore;
import net.ofatech.controlcore.domain.ports.config.KeyBindStore;
import net.ofatech.controlcore.domain.ports.config.KeyGameActionStore;
import net.ofatech.controlcore.domain.ports.config.MaintenanceStore;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.PendingRestoreStore;
import net.ofatech.controlcore.domain.ports.config.SettingPermissionStore;
import net.ofatech.controlcore.domain.ports.config.SettingStore;
import net.ofatech.controlcore.domain.ports.config.SettingsProvider;
import net.ofatech.controlcore.domain.ports.config.SnapshotStore;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.platform.Platform;
import net.ofatech.controlcore.domain.ports.platform.PortBinder;
import net.ofatech.controlcore.fakes.FakePlatform;
import net.ofatech.controlcore.infrastructure.persistence.JsonActiveProfileStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonAnnouncementStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonAutomationRuleStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonCustomKeyBindStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonKeyBindStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonKeyGameActionStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonLinesChangeLog;
import net.ofatech.controlcore.infrastructure.persistence.JsonMaintenanceStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonPendingRestoreStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonPlayerDataStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingPermissionStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonSnapshotStore;
import net.ofatech.controlcore.infrastructure.persistence.SplitAutomationRuleStore;
import net.ofatech.controlcore.infrastructure.platforms.hytale.config.HytaleSettingsProvider;

/** The fake platform with the file stores of the real one, at the file names HytalePlatform gives them. */
final class DiskPlatform implements Platform {

    final FakePlatform fake = new FakePlatform();
    final Path dir;
    final JsonPlayerDataStore playerData;
    final JsonSettingStore settings;
    final JsonSettingStore worldSettings;
    final JsonKeyBindStore keyBinds;
    final JsonCustomKeyBindStore customBinds;
    final JsonKeyGameActionStore gameActions;
    final JsonAutomationRuleStore oneTimeRules;
    final JsonAutomationRuleStore eventRules;
    final SplitAutomationRuleStore rules;
    final JsonMaintenanceStore maintenance;
    final JsonPendingRestoreStore pendingRestore;
    final JsonAnnouncementStore announcements;
    final JsonActiveProfileStore activeProfile;
    final JsonSnapshotStore snapshots;
    final JsonLinesChangeLog history;
    final JsonSettingPermissionStore permissions;
    final SettingsProvider settingsProvider;

    DiskPlatform(Path dir) {
        this.dir = dir;
        fake.settingsDirectory = dir;
        var log = fake.log;
        playerData = new JsonPlayerDataStore(dir.resolve("players.json"), log);
        settings = new JsonSettingStore(dir.resolve("SettingValues.json"), log);
        worldSettings = new JsonSettingStore(dir.resolve("WorldSettings.json"), log);
        keyBinds = new JsonKeyBindStore(dir.resolve("KeyBinds.json"), log);
        customBinds = new JsonCustomKeyBindStore(dir.resolve("CustomKeyBinds.json"), log);
        gameActions = new JsonKeyGameActionStore(dir.resolve("KeyGameActions.json"), log);
        oneTimeRules = new JsonAutomationRuleStore(dir.resolve("AutomationRules.json"), log);
        eventRules = new JsonAutomationRuleStore(dir.resolve("AutomationEventRules.json"), log);
        rules = new SplitAutomationRuleStore(oneTimeRules, eventRules, log);
        maintenance = new JsonMaintenanceStore(dir.resolve("Maintenance.json"), log);
        pendingRestore =
                new JsonPendingRestoreStore(dir.resolve("PendingRestore.json"), dir.resolve("pending-restore"), log);
        announcements = new JsonAnnouncementStore(dir.resolve("Announcements.json"), log);
        activeProfile = new JsonActiveProfileStore(dir.resolve("ActiveProfile.json"), log);
        snapshots = new JsonSnapshotStore(dir.resolve("snapshots"), log);
        history = new JsonLinesChangeLog(dir.resolve("history"), log);
        permissions = new JsonSettingPermissionStore(dir.resolve("SettingPermissions.json"), log);
        settingsProvider = new HytaleSettingsProvider(dir, log);
    }

    List<OwnFiles.Problem> problems() {
        var all = new java.util.ArrayList<OwnFiles.Problem>();
        for (Object store : List.of(
                playerData,
                settings,
                worldSettings,
                keyBinds,
                customBinds,
                gameActions,
                oneTimeRules,
                eventRules,
                maintenance,
                pendingRestore,
                announcements,
                activeProfile,
                permissions)) {
            ((net.ofatech.controlcore.infrastructure.persistence.OwnFile) store)
                    .problem()
                    .ifPresent(all::add);
        }
        return all;
    }

    void flush() {
        playerData.flush();
        settings.flush();
        keyBinds.flush();
        gameActions.flush();
    }

    @Override
    public String name() {
        return "Disk";
    }

    @Override
    public void bind(PortBinder binder) {
        Set<Class<?>> mine = Set.of(
                PlayerData.class,
                SettingStore.class,
                KeyBindStore.class,
                CustomKeyBindStore.class,
                KeyGameActionStore.class,
                AutomationRuleStore.class,
                MaintenanceStore.class,
                PendingRestoreStore.class,
                AnnouncementStore.class,
                ActiveProfileStore.class,
                SnapshotStore.class,
                ChangeLogStore.class,
                SettingPermissionStore.class,
                SettingsProvider.class,
                OwnFiles.class);
        fake.bind(new PortBinder() {
            @Override
            public <T> void bind(Class<T> port, T implementation) {
                if (!mine.contains(port)) {
                    binder.bind(port, implementation);
                }
            }
        });
        binder.bind(PlayerData.class, playerData);
        binder.bind(SettingStore.class, settings);
        binder.bind(KeyBindStore.class, keyBinds);
        binder.bind(CustomKeyBindStore.class, customBinds);
        binder.bind(KeyGameActionStore.class, gameActions);
        binder.bind(AutomationRuleStore.class, rules);
        binder.bind(MaintenanceStore.class, maintenance);
        binder.bind(PendingRestoreStore.class, pendingRestore);
        binder.bind(AnnouncementStore.class, announcements);
        binder.bind(ActiveProfileStore.class, activeProfile);
        binder.bind(SnapshotStore.class, snapshots);
        binder.bind(ChangeLogStore.class, history);
        binder.bind(SettingPermissionStore.class, permissions);
        binder.bind(SettingsProvider.class, settingsProvider);
        binder.bind(OwnFiles.class, this::problems);
    }

    @Override
    public void connect(EventPublisher publisher) {
        fake.connect(publisher);
    }
}
