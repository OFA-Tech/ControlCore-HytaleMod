package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.keys.KeySignal;
import net.ofatech.controlcore.domain.model.mods.ModDependency;
import net.ofatech.controlcore.domain.model.mods.ModsView;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.fakes.RecordingControlPanelView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ControlPanelRuntimeTest extends RuntimeTestBase {

    @Test
    void commandFallsBackToTheBuiltInUiWithoutAUiMod() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");

        var result = platform.commands.run(COMMAND, admin, Map.of());

        assertThat(result.isSuccess()).isTrue();
        assertThat(platform.controlPanel.opened)
                .containsExactly(new RecordingControlPanelView.Opened(admin.id(), platform.serverConfig.settings));
        assertThat(platform.log.contains("Control panel is available (built-in Hytale UI)"))
                .isTrue();
    }

    @Test
    void anyPlayerCanOpenTheirPreferences() {
        runtime.setup();
        runtime.start();
        PlayerInfo player = platform.players.join("Player");
        var spec = platform.commands.commands.get("prefs").spec();

        var result = platform.commands.run("prefs", player, Map.of());

        assertThat(spec.permission()).isEmpty();
        assertThat(spec.playerOnly()).isTrue();
        assertThat(result.isSuccess()).isTrue();
        assertThat(platform.controlPanel.players()).containsExactly(player.id());
        assertThat(platform.controlPanel.lastRequest).isEqualTo(ControlPanelRequest.PLAYER_PREFERENCES);
    }

    @Test
    void thePanelKeyOpensTheWholePanelForAdminsAndPreferencesForPlayers() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");
        PlayerInfo guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(
                guest.id(), net.ofatech.controlcore.fakes.FakePlatform.andActionNodes(OPERATION_NODES));

        pressPanelKey(admin);
        assertThat(platform.controlPanel.lastRequest).isEqualTo(ControlPanelRequest.ALL);

        pressPanelKey(guest);
        assertThat(platform.controlPanel.lastRequest).isEqualTo(ControlPanelRequest.PLAYER_PREFERENCES);
        assertThat(platform.controlPanel.players()).containsExactly(admin.id(), guest.id());
    }

    @Test
    void theMenuHasPlayersOnlyForViewersWithThatRight() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");
        PlayerInfo helper = platform.players.join("Helper");
        platform.deniedNodesFor.put(
                helper.id(),
                net.ofatech.controlcore.fakes.FakePlatform.andActionNodes(
                        List.of("admin", "settings", "bans", "players")));

        platform.commands.run(COMMAND, admin, Map.of());
        assertThat(HubMenu.tabs(ControlPanelRequest.ALL, platform.controlPanel.lastContent))
                .startsWith(
                        ControlPanelTab.HOME,
                        ControlPanelTab.LAND,
                        ControlPanelTab.PEOPLE,
                        ControlPanelTab.PLAYER_PREFS)
                .containsSubsequence(ControlPanelTab.MOD_HUB, ControlPanelTab.SERVER_CONFIGS, ControlPanelTab.PLAYERS);
        assertThat(HubMenu.tabs(ControlPanelRequest.PLAYER_PREFERENCES, platform.controlPanel.lastContent))
                .containsExactly(
                        ControlPanelTab.HOME,
                        ControlPanelTab.LAND,
                        ControlPanelTab.PEOPLE,
                        ControlPanelTab.PLAYER_PREFS,
                        ControlPanelTab.KEYMAPS,
                        ControlPanelTab.MODS,
                        ControlPanelTab.MOD_HUB);

        pressPanelKey(helper);
        assertThat(platform.controlPanel.lastRequest).isEqualTo(ControlPanelRequest.ALL);
        assertThat(HubMenu.tabs(ControlPanelRequest.ALL, platform.controlPanel.lastContent))
                .contains(ControlPanelTab.SERVER_CONFIGS)
                .doesNotContain(ControlPanelTab.PLAYERS);
    }

    private static final List<String> OPERATION_NODES = List.of(
            "admin",
            "settings",
            "announcements",
            "backups",
            "bans",
            "players",
            "restart",
            "maintenance",
            "history",
            "history.rollback",
            "snapshots");

    @ParameterizedTest
    @CsvSource({
        "history,HISTORY",
        "history.rollback,HISTORY",
        "snapshots,HISTORY",
        "maintenance,HEALTH",
        "restart,HEALTH"
    })
    void aHolderOfOneNodeOpensThePanelOnTheTabForItAndSeesNothingElse(String node, ControlPanelTab tab) {
        runtime.setup();
        runtime.start();
        PlayerInfo holder = platform.players.join("Holder");
        platform.deniedNodesFor.put(
                holder.id(),
                net.ofatech.controlcore.fakes.FakePlatform.andActionNodes(OPERATION_NODES.stream()
                        .filter(other -> !other.equals(node))
                        .toList()));

        pressPanelKey(holder);

        assertThat(platform.controlPanel.lastRequest).isEqualTo(ControlPanelRequest.ALL);
        var content = platform.controlPanel.lastContent;
        assertThat(HubMenu.tabs(ControlPanelRequest.ALL, content))
                .contains(tab)
                .doesNotContain(ControlPanelTab.PLAYERS, ControlPanelTab.PERMISSIONS, ControlPanelTab.AUTOMATION);
        assertThat(content.players()).isEmpty();
        assertThat(content.permissions()).isEmpty();
        assertThat(content.diagnostics()).isEmpty();
        assertThat(content.history().isPresent()).isEqualTo(node.startsWith("history"));
        assertThat(content.snapshots().isPresent()).isEqualTo(node.equals("snapshots"));
        assertThat(content.maintenance().isPresent()).isEqualTo(node.equals("maintenance"));
        assertThat(content.restart().isPresent()).isEqualTo(node.equals("restart"));
    }

    @Test
    void aHolderOfOnlyTheRollbackNodeSeesNoChangesButMayRollOneBack() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");
        PlayerInfo holder = platform.players.join("Holder");
        platform.deniedNodesFor.put(
                holder.id(),
                OPERATION_NODES.stream()
                        .filter(other -> !other.equals("history.rollback"))
                        .toList());
        platform.commands.run("cc-set", admin, Map.of("id", "controlcore:welcome-message", "value", "Hi"));

        pressPanelKey(holder);

        var history = platform.controlPanel.lastContent.history().orElseThrow();
        assertThat(history.canRollback()).isTrue();
        assertThat(history.entries()).isEmpty();
        assertThat(history.entries(200)).isEmpty();
        assertThat(history.total()).isZero();
        assertThat(history.targets()).isEmpty();
    }

    private void pressPanelKey(PlayerInfo player) {
        platform.input.hold(player.id(), KeySignal.CROUCHING);
        platform.input.press(player.id(), KeySignal.USE);
    }

    @Test
    void adminsCanSwitchThePanelOffAndOnWithSettingsCommands() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");

        var set = platform.commands.run(
                "cc-set", admin, Map.of("id", "ControlCore:Control-Panel-Enabled", "value", "off"));
        var blocked = platform.commands.run(COMMAND, admin, Map.of());
        var reset = platform.commands.run("cc-reset", admin, Map.of("id", "controlcore:control-panel-enabled"));
        var opened = platform.commands.run(COMMAND, admin, Map.of());

        assertThat(set.value().text().orElse("")).contains("controlcore:control-panel-enabled is now false.");
        assertThat(platform.settingStore.values).isEmpty();
        assertThat(blocked.error().code()).isEqualTo("ControlPanel.Disabled");
        assertThat(reset.value().text().orElse(""))
                .contains("controlcore:control-panel-enabled is now true (default).");
        assertThat(opened.isSuccess()).isTrue();
        assertThat(platform.log.contains("Admin set controlcore:control-panel-enabled"))
                .isTrue();
    }

    @Test
    void settingsCommandsAlsoReadAndChangeTheServersConfig() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");

        var get = platform.commands.run("cc-get", admin, Map.of("id", "server:server-name"));
        var set = platform.commands.run("cc-set", admin, Map.of("id", "server:server-name", "value", "New Name"));
        var restart =
                platform.commands.run("cc-set", admin, Map.of("id", "server:defaults.game-mode", "value", "Adventure"));
        var locked = platform.commands.run("cc-set", admin, Map.of("id", "server:version", "value", "5"));
        var lockedDetails = platform.commands.run("cc-get", admin, Map.of("id", "server:version"));
        var reset = platform.commands.run("cc-reset", admin, Map.of("id", "server:server-name"));

        assertThat(get.value().text().orElse("")).contains("server:server-name", "Test Server");
        assertThat(set.value().text().orElse("")).contains("server:server-name is now New Name.");
        assertThat(restart.value().text().orElse("")).contains("Applies after a restart.");
        assertThat(locked.isFailure()).isTrue();
        assertThat(lockedDetails.value().text().orElse("")).contains("Read-only.");
        assertThat(reset.value().text().orElse("")).contains("server:server-name is now");
    }

    @Test
    void thePanelOpensOnEachPlayersStartTab() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");

        platform.commands.run(COMMAND, admin, Map.of());
        var first = platform.controlPanel.lastTab;
        platform.commands.run("cc-pref", admin, Map.of("id", "controlcore:panel-start-tab", "value", "mod settings"));
        platform.commands.run(COMMAND, admin, Map.of());

        assertThat(first).isEqualTo(ControlPanelTab.SERVER_CONFIGS);
        assertThat(platform.controlPanel.lastTab).isEqualTo(ControlPanelTab.MOD_SETTINGS);
        assertThat(platform.controlPanel.lastContent.settings().snapshot(SettingScope.SERVER, Optional.empty()))
                .extracting(snapshot -> snapshot.id().toString())
                .filteredOn(
                        id -> !id.startsWith("controlcore:hud-rule.") && !id.equals("controlcore:hud-context-rules"))
                .containsExactly(
                        "controlcore:control-panel-enabled",
                        "controlcore:default-theme",
                        "controlcore:empty-hand-keys",
                        "controlcore:history-days",
                        "controlcore:keys-keep-game-action",
                        "controlcore:welcome-message",
                        "controlcore:welcome-message-color",
                        "controlcore:automation-enabled",
                        "controlcore:player-heads",
                        "controlcore:warning-steps",
                        "controlcore:guide-off-mods",
                        "controlcore:all-keys-in-lists",
                        "controlcore:key-detect-mode",
                        "controlcore:block-changes-per-owner",
                        "controlcore:block-changes-per-tick",
                        "controlcore:claim-chunks",
                        "controlcore:claim-closed-worlds",
                        "controlcore:claim-count",
                        "controlcore:claim-trusted",
                        "controlcore:machines-change-blocks",
                        "controlcore:machines-of-absent-players",
                        "controlcore:nature-changes-blocks",
                        "controlcore:nature-in-claims",
                        "controlcore:player-claims",
                        "controlcore:ignore-hides-chat",
                        "controlcore:private-messages",
                        "controlcore:teleport-closed-worlds",
                        "controlcore:teleport-requests",
                        "controlcore:teleport-wait",
                        "controlcore:chat-filter-anywhere",
                        "controlcore:chat-filter-message",
                        "controlcore:chat-filter-words",
                        "controlcore:chat-spam-max-lines",
                        "controlcore:chat-spam-max-same",
                        "controlcore:chat-spam-same-seconds",
                        "controlcore:chat-spam-window-seconds",
                        "controlcore:mods-hidden",
                        "controlcore:player-jump",
                        "controlcore:player-speed",
                        "controlcore:aliases-max",
                        "controlcore:chunk-sections-per-second",
                        "controlcore:chunk-sections-per-tick",
                        "controlcore:entity-warning",
                        "controlcore:health-history",
                        "controlcore:lag-spike-tick-millis",
                        "controlcore:lag-spike-tps",
                        "controlcore:pause-empty-worlds",
                        "controlcore:slowdown-above",
                        "controlcore:slowdown-below",
                        "controlcore:slowdown-protection",
                        "controlcore:slowdown-spawning",
                        "controlcore:slowdown-view-minimum",
                        "controlcore:player-checks-ignored-mods",
                        "controlcore:stopped-player-commands",
                        "controlcore:hub-page.controlcore.reports.enabled",
                        "controlcore:hub-page.controlcore.reports.order",
                        "controlcore:hub-page.controlcore.reports.pinned",
                        "controlcore:restart-backup-first",
                        "controlcore:restart-countdown",
                        "controlcore:restart-schedule");
    }

    @Test
    void turningModsOnAndOffFollowsTheirDependencies() {
        platform.modCatalog.add("Acme:Core", false);
        platform.modCatalog.add(
                "Acme:Homes",
                false,
                new ModDependency("Acme:Core", ">=1.0.0", false, ModDependency.Status.OK),
                new ModDependency("Acme:Maps", "", true, ModDependency.Status.MISSING));
        platform.modCatalog.add(
                "Acme:Warps", false, new ModDependency("Acme:Homes", "", false, ModDependency.Status.OK));
        platform.modCatalog.add(
                "Acme:Broken", false, new ModDependency("Other:Lib", ">=2.0.0", false, ModDependency.Status.MISSING));
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");
        platform.commands.run(COMMAND, admin, Map.of());
        var mods = platform.controlPanel.lastContent.mods();

        assertThat(entry(mods, "Acme:Core").neededBy()).containsExactly("Homes");
        assertThat(entry(mods, "Acme:Homes").hasProblems())
                .as("optional missing is fine")
                .isFalse();
        assertThat(entry(mods, "Acme:Broken").hasProblems()).isTrue();
        assertThat(mods.alsoChanged("Acme:Core", false))
                .extracting(e -> e.mod().id())
                .containsExactlyInAnyOrder("Acme:Homes", "Acme:Warps");

        assertThat(mods.setEnabled("Acme:Core", false).isSuccess()).isTrue();
        assertThat(entry(mods, "Acme:Warps").mod().enabledAfterRestart()).isFalse();
        assertThat(platform.changeLog.records).hasSize(3);

        assertThat(mods.alsoChanged("Acme:Warps", true))
                .extracting(e -> e.mod().id())
                .containsExactlyInAnyOrder("Acme:Homes", "Acme:Core");
        assertThat(mods.setEnabled("Acme:Warps", true).isSuccess()).isTrue();
        assertThat(entry(mods, "Acme:Core").mod().enabledAfterRestart()).isTrue();
        assertThat(entry(mods, "Acme:Homes").mod().dependencies())
                .extracting(ModDependency::status)
                .containsExactly(ModDependency.Status.OK, ModDependency.Status.MISSING);
    }

    private static ModsView.Entry entry(ModsView mods, String id) {
        return mods.list().stream()
                .filter(e -> e.mod().id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void theModsTabLinksModsToTheirSettingsAndLetsAdminsTurnThemOff() {
        platform.modCatalog.add("OFATech:ControlCore", false);
        platform.modCatalog.add("Acme:Homes", false);
        platform.modCatalog.add("Hytale:Weather", true);
        runtime.setup();
        runtime.start();
        ControlCoreApi.get()
                .settings()
                .register(SettingDefinition.server("homes", "max", SettingType.integer(1, 9), 3));
        PlayerInfo admin = platform.players.join("Admin");
        PlayerInfo player = platform.players.join("Player");

        platform.commands.run(COMMAND, admin, Map.of());
        var mods = platform.controlPanel.lastContent.mods();
        var homes = mods.list().stream()
                .filter(e -> e.mod().id().equals("Acme:Homes"))
                .findFirst()
                .orElseThrow();
        var self = mods.list().stream()
                .filter(e -> e.mod().id().equals("OFATech:ControlCore"))
                .findFirst()
                .orElseThrow();
        var weather =
                mods.list().stream().filter(e -> e.mod().core()).findFirst().orElseThrow();

        assertThat(homes.namespace()).contains("homes");
        assertThat(homes.hasServerSettings()).isTrue();
        assertThat(self.namespace()).contains("controlcore");
        assertThat(self.hasKeys()).isTrue();
        assertThat(self.manageable()).as("cannot turn itself off").isFalse();
        assertThat(weather.manageable()).isFalse();
        assertThat(homes.manageable()).isTrue();

        assertThat(mods.setEnabled("Acme:Homes", false).isSuccess()).isTrue();
        assertThat(platform.modCatalog.mods().stream()
                        .filter(m -> m.id().equals("Acme:Homes"))
                        .findFirst()
                        .orElseThrow()
                        .changesAfterRestart())
                .isTrue();
        assertThat(mods.setEnabled("Hytale:Weather", false).error().code()).isEqualTo("Mods.Forbidden");

        platform.commands.run("cc-set", admin, Map.of("id", "controlcore:mods-hidden", "value", "Acme:Homes"));
        platform.deniedNodes.addAll(List.of("settings", "admin"));
        platform.commands.run("prefs", player, Map.of());
        var playersView = platform.controlPanel.lastContent.mods();
        assertThat(playersView.canManage()).isFalse();
        assertThat(playersView.list()).extracting(e -> e.mod().id()).doesNotContain("Acme:Homes");
        assertThat(playersView.setEnabled("OFATech:ControlCore", false).isFailure())
                .isTrue();

        var opened = platform.commands.run("cc-config", player, Map.of("mod", "controlcore"));
        assertThat(opened.isSuccess()).isTrue();
        assertThat(platform.controlPanel.lastContent.focus()).contains("controlcore");
        assertThat(platform.commands
                        .run("cc-config", player, Map.of("mod", "nothing"))
                        .error()
                        .code())
                .isEqualTo("Mods.Unknown");
    }
}
