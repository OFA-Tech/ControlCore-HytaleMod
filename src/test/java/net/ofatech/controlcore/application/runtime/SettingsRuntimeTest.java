package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.serverconfig.ConfigEntry;
import net.ofatech.controlcore.domain.model.serverconfig.ConfigValueKind;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SettingsRuntimeTest extends RuntimeTestBase {

    @Test
    void settingsCommandsAreRegisteredWithTheirPermissions() {
        runtime.setup();

        assertThat(platform.commands.commands)
                .containsKeys("cc-settings", "cc-get", "cc-set", "cc-reset", "cc-prefs", "cc-pref", "cc-pref-reset");
        assertThat(platform.commands.commands.get("cc-set").spec().permission())
                .as("checked per setting")
                .isEmpty();
        assertThat(platform.commands.commands.get("cc-perm").spec().permission())
                .contains("settings");
        assertThat(platform.commands.commands.get("cc-input-probe").spec().permission())
                .as("debug tools are not for every admin")
                .contains("debug");
        assertThat(platform.commands.commands.get("cc-key-probe").spec().permission())
                .contains("debug");
        assertThat(platform.commands.commands.get("cc-pref").spec().permission())
                .isEmpty();
        assertThat(platform.commands.commands.get("cc-pref").spec().playerOnly())
                .isTrue();
    }

    @Test
    void adminsLetOtherPlayersSeeOrChangeSingleSettings() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");
        PlayerInfo moderator = platform.players.join("Moderator");
        String welcome = "controlcore:welcome-message";

        var rule = platform.commands.run(
                "cc-perm", admin, Map.of("target", welcome, "side", "edit", "node", "mods.welcome"));
        var viewRule = platform.commands.run(
                "cc-perm", admin, Map.of("target", "controlcore:show-welcome-message", "side", "both", "node", "x"));
        platform.deniedNodes.addAll(List.of("settings", "admin"));

        var changed = platform.commands.run("cc-set", moderator, Map.of("id", welcome, "value", "Hi"));
        var hidden = platform.commands.run(
                "cc-set", moderator, Map.of("id", "controlcore:control-panel-enabled", "value", "off"));
        var opened = platform.commands.run(COMMAND, moderator, Map.of());
        var listed = platform.commands.run("cc-settings", moderator, Map.of());

        assertThat(rule.value().text().orElseThrow())
                .contains("setting:" + welcome + ": see (inherits), change mods.welcome");
        assertThat(viewRule.isSuccess()).isTrue();
        assertThat(changed.value().text().orElseThrow()).contains(welcome + " is now Hi.");
        assertThat(hidden.error().code()).isEqualTo("Settings.UnknownSetting");
        assertThat(opened.isSuccess()).isTrue();
        assertThat(listed.value().text().orElseThrow())
                .contains("controlcore:welcome-message = Hi")
                .doesNotContain("controlcore:control-panel-enabled");

        platform.commands.run("cc-perm", admin, Map.of("target", welcome, "side", "edit", "node", "default"));
        platform.commands.run("cc-perm", admin, Map.of("target", welcome, "side", "view", "node", "everyone"));
        var readOnly = platform.commands.run("cc-set", moderator, Map.of("id", welcome, "value", "Bye"));
        var read = platform.commands.run("cc-get", moderator, Map.of("id", welcome));

        assertThat(readOnly.error().code()).isEqualTo("Settings.Forbidden");
        assertThat(read.isSuccess()).isTrue();

        platform.commands.run("cc-perm", admin, Map.of("target", welcome, "side", "view", "node", "default"));
        platform.deniedNodes.add("players");
        platform.deniedNodes.add("bans");
        platform.deniedNodes.add("announcements");
        platform.deniedNodes.add("backups");
        platform.deniedNodes.add("restart");
        platform.deniedNodes.addAll(net.ofatech.controlcore.fakes.FakePlatform.PLAYER_ACTION_NODES);
        platform.deniedNodes.addAll(List.of("maintenance", "history", "history.rollback", "snapshots"));
        assertThat(platform.commands.run(COMMAND, moderator, Map.of()).error().code())
                .isEqualTo("ControlPanel.Forbidden");
    }

    @Test
    void listAndGetDescribeSettings() {
        runtime.setup();
        PlayerInfo admin = platform.players.join("Admin");

        var list = platform.commands.run("cc-settings", admin, Map.of());
        var get = platform.commands.run("cc-get", admin, Map.of("id", "controlcore:control-panel-enabled"));
        var bad = platform.commands.run("cc-get", admin, Map.of("id", "nope"));

        assertThat(list.value().text().orElseThrow())
                .contains("[ControlCore]", "controlcore:control-panel-enabled = true (default)");
        assertThat(get.value().text().orElseThrow()).contains("Control panel enabled", "Type: boolean");
        assertThat(bad.error().code()).isEqualTo("Settings.InvalidId");
    }

    @Test
    void otherModsCanRegisterSettingsAndPlayersSetTheirPreferences() {
        runtime.setup();
        PlayerInfo player = platform.players.join("Player");
        var settings = ControlCoreApi.get().settings();
        var compact = settings.register(SettingDefinition.player("hud", "compact", SettingType.bool(), false))
                .value();

        var set = platform.commands.run("cc-pref", player, Map.of("id", "hud:compact", "value", "yes"));
        var prefs = platform.commands.run("cc-prefs", player, Map.of());
        var wrongScope = platform.commands.run(
                "cc-pref", player, Map.of("id", "controlcore:control-panel-enabled", "value", "false"));

        assertThat(set.isSuccess()).isTrue();
        assertThat(compact.get(player.id())).isTrue();
        assertThat(prefs.value().text().orElseThrow()).contains("hud:compact = true");
        assertThat(wrongScope.error().code()).isEqualTo("Settings.WrongScope");
    }

    @Test
    void aDisabledSettingIsRefusedWithTheSameReasonByTheCommandTheApiAndAnActingPlayer() {
        runtime.setup();
        PlayerInfo admin = platform.players.join("Admin");
        var settings = ControlCoreApi.get().settings();
        var feature = settings.register(SettingDefinition.server("homes", "feature", SettingType.bool(), false))
                .value();
        var limit = settings.register(SettingDefinition.server("homes", "limit", SettingType.integer(1, 50), 3)
                        .enabledWhen("homes:feature"))
                .value();
        var id = SettingId.of("homes:limit");

        var byCommand = platform.commands.run("cc-set", admin, Map.of("id", "homes:limit", "value", "7"));
        var byResetCommand = platform.commands.run("cc-reset", admin, Map.of("id", "homes:limit"));
        var byApi = settings.write(id, Optional.empty(), "7");
        var byActing = settings.actingFor(admin.id()).write(id, Optional.empty(), "7");
        var byHandle = limit.set(7);

        assertThat(byCommand.isFailure()).isTrue();
        assertThat(byResetCommand.isFailure()).isTrue();
        assertThat(byApi.isFailure()).isTrue();
        assertThat(byActing.isFailure()).isTrue();
        assertThat(byHandle.isFailure()).isTrue();
        for (String code : List.of(
                byCommand.error().code(),
                byResetCommand.error().code(),
                byApi.error().code(),
                byActing.error().code(),
                byHandle.error().code())) {
            assertThat(code).isEqualTo("Settings.Disabled");
        }
        assertThat(byCommand.error().description())
                .isEqualTo("homes:limit can be changed only while homes:feature is on.");
        assertThat(limit.get()).isEqualTo(3);

        feature.set(true);

        assertThat(platform.commands
                        .run("cc-set", admin, Map.of("id", "homes:limit", "value", "7"))
                        .isSuccess())
                .isTrue();
        assertThat(limit.get()).isEqualTo(7);
    }

    @Test
    void aModChecksItsSettingAgainstAnotherThroughTheApi() {
        runtime.setup();
        PlayerInfo admin = platform.players.join("Admin");
        var settings = ControlCoreApi.get().settings();
        var high = settings.register(SettingDefinition.server("zones", "high", SettingType.integer(0, 100), 50))
                .value();
        var low = settings.register(SettingDefinition.server("zones", "low", SettingType.integer(0, 100), 10))
                .value();
        var id = SettingId.of("zones:low");

        var accepted = settings.require(
                id,
                value -> Integer.parseInt(value) < high.get()
                        ? Result.success()
                        : Result.failure(Error.validation("Zones.Order", "Low must stay below high.")));
        var ownRefused = settings.require(SettingId.of("controlcore:slowdown-below"), value -> Result.success());

        var byCommand = platform.commands.run("cc-set", admin, Map.of("id", "zones:low", "value", "60"));

        assertThat(accepted.isSuccess()).isTrue();
        assertThat(ownRefused.error().code()).isEqualTo("Settings.OwnSetting");
        assertThat(byCommand.error().code()).isEqualTo("Zones.Order");
        assertThat(low.set(20).isSuccess()).isTrue();
        assertThat(low.set(70).error().code()).isEqualTo("Zones.Order");
        assertThat(settings.write(id, Optional.empty(), "80").error().code()).isEqualTo("Zones.Order");
        assertThat(low.get()).isEqualTo(20);
    }

    @Test
    void joiningPlayersGetTheWelcomeMessageUnlessTheyTurnItOff() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");
        PlayerInfo quiet = platform.players.join("Quiet");

        platform.connectedPublisher.publish(new PlayerJoined(admin));
        platform.commands.run("cc-set", admin, Map.of("id", "controlcore:welcome-message", "value", "Hi {player}!"));
        platform.commands.run("cc-pref", quiet, Map.of("id", "controlcore:show-welcome-message", "value", "off"));
        platform.connectedPublisher.publish(new PlayerJoined(admin));
        platform.connectedPublisher.publish(new PlayerJoined(quiet));

        assertThat(platform.messenger.textsTo(admin.id()).stream().filter(text -> !text.contains("/prefs")))
                .containsExactly("Hi Admin!");
        assertThat(platform.messenger.textsTo(quiet.id()).stream().filter(text -> !text.contains("/prefs")))
                .isEmpty();
    }

    static class ReviewRound2RuntimeTest extends RuntimeTestBase {

        private static final String START_TAB = "controlcore:panel-start-tab";
        private static final String DAYS = "controlcore:history-days";

        private PlayerInfo admin;
        private PlayerInfo builder;

        @BeforeEach
        void startUp() {
            platform.serverConfig.entries.add(new ConfigEntry(
                    "MotdText",
                    "General",
                    "Message of the day",
                    "Shown zyzzyva to everyone",
                    ConfigValueKind.TEXT,
                    List.of(),
                    0,
                    0,
                    "hi",
                    Optional.of("hi"),
                    SettingAccess.EDITABLE));
            platform.modCatalog.add("Test:Base", false);
            runtime.setup();
            runtime.start();
            admin = platform.players.join("Admin");
            builder = platform.players.join("Builder");
            platform.deniedNodesFor.put(builder.id(), List.of("settings", "admin"));
        }

        private static String text(Result<Reply> result) {
            assertThat(result.isSuccess()).as("%s", result).isTrue();
            return result.value().text().orElse("");
        }

        private Result<Reply> console(String name, Map<String, Object> args) {
            return platform.commands.runAsConsole(name, args);
        }

        @Test
        void ccConfigsSearchFindsAKeyByItsDescriptionLikeThePanel() {
            assertThat(text(console("cc-configs", Map.of("search", "zyzzyva"))))
                    .contains("server:motd-text")
                    .doesNotContain("server:server-name");
        }

        @Test
        void restoringPermissionsWithASearchMatchesTheSettingsDescription() {
            text(console("cc-perm", Map.of("target", START_TAB, "side", "edit", "node", "staff.tab")));
            text(console("cc-perm", Map.of("target", DAYS, "side", "edit", "node", "staff.days")));

            text(console(
                    "cc-restore-defaults",
                    Map.of("section", "permissions", "step", "confirm", "search", "preference")));

            assertThat(platform.settingPermissions.rules)
                    .doesNotContainKey("setting:" + START_TAB)
                    .containsKey("setting:" + DAYS);
        }

        @Test
        void theWhitelistListStopsAtTwentyAndSaysHowManyMore() {
            for (int i = 0; i < 22; i++) {
                PlayerInfo player = platform.players.join("Listed" + i);
                text(console("cc-whitelist-add", Map.of("player", player.name())));
            }

            String listed = text(console("cc-whitelist", Map.of()));

            assertThat(listed.lines().filter(line -> line.startsWith("- "))).hasSize(20);
            assertThat(listed).contains("22", "2 more");
        }

        @Test
        void historyShowsAHiddenModsNameOnlyToThoseWhoSeeTheMod() {
            text(console("cc-mod-off", Map.of("mod", "Test:Base", "confirm", "all")));
            text(console("cc-set", Map.of("id", "controlcore:mods-hidden", "value", "Test:Base")));
            HistoryApi history = ControlCoreApi.get().history();

            List<String> adminSees =
                    history.actingFor(admin.id()).list(Optional.of(HistoryApi.Kind.MOD), "", 0).stream()
                            .map(HistoryApi.Change::what)
                            .toList();
            List<String> builderSees =
                    history.actingFor(builder.id()).list(Optional.of(HistoryApi.Kind.MOD), "", 0).stream()
                            .map(HistoryApi.Change::what)
                            .toList();

            assertThat(adminSees).hasSize(1).allMatch(what -> what.contains("Base") && !what.contains("Test:Base"));
            assertThat(builderSees).noneMatch(what -> what.contains("Base") && !what.contains("Test:Base"));
        }
    }
}
