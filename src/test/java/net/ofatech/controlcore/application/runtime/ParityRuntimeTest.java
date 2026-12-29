package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.automation.Rule;
import net.ofatech.controlcore.domain.model.history.HistoryView;
import net.ofatech.controlcore.domain.model.hud.Overlay;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;
import net.ofatech.controlcore.domain.model.mods.ModDependency;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.model.settings.DefaultsView;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.ports.command.ArgSpec;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakeCommandRegistrar;
import net.ofatech.controlcore.infrastructure.i18n.BundledTranslations;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ParityRuntimeTest {
    static class ParityDocTest extends RuntimeTestBase {

        private static final Path DOC = Path.of("docs", "parity.md");
        private static final Pattern COMMAND = Pattern.compile("`/([a-z][a-z-]*)");
        private static final Pattern API = Pattern.compile("([a-zA-Z]+)\\(\\)\\.([a-zA-Z]+)");

        private static final Set<String> API_ONLY_SECTIONS =
                Set.of("events", "scheduler", "sessions", "actions", "playerData");
        private static final Set<String> API_ONLY_METHODS = Set.of("actingFor", "register", "unregister");
        private static final Set<String> API_ONLY = Set.of(
                "avatars().show",
                // A mod declares its own colour; the owner picks it in Mod Settings or with /cc-set.
                "recolour().colour",
                "settings().setModName",
                "settings().modName",
                "settings().setCategoryPermission",
                "settings().require",
                "settings().categoryPermission",
                "settings().onAnyChange",
                "players().rights",
                "permissions().has",
                "clashes().table",
                "links().askFirst",
                "links().askAll",
                "saves().file",
                "saves().player",
                "notifications().message",
                "notifications().broadcast",
                "notifications().toAdmins",
                "notifications().title",
                "notifications().titleAll");

        @Test
        void everyCommandInTheDocIsRegisteredAndEveryRegisteredCommandIsInTheDoc() throws IOException {
            runtime.setup();

            Set<String> documented = column("Command", COMMAND, matcher -> matcher.group(1));
            Set<String> registered = new TreeSet<>(platform.commands.commands.keySet());

            assertThat(registered).isNotEmpty();
            assertThat(documented).as("commands in docs/parity.md").isSubsetOf(registered);
            assertThat(registered).as("registered commands").isSubsetOf(documented);
        }

        /** Approved as commands only; a new control needs an approved drawing first (CC-250, CC-156). */
        private static final Set<String> SCREEN_WAITS =
                Set.of("cc-snapshot-export", "cc-snapshot-import", "cc-alias-add", "cc-alias-remove", "cc-aliases");

        @Test
        void everyRegisteredCommandHasAScreenInTheDoc() throws IOException {
            runtime.setup();
            Set<String> withScreen = new TreeSet<>();
            int command = -1;
            int panel = -1;
            for (String line : Files.readAllLines(DOC)) {
                if (!line.startsWith("|")) {
                    command = panel = -1;
                    continue;
                }
                List<String> cells =
                        Arrays.stream(line.split("\\|")).map(String::strip).toList();
                if (command < 0) {
                    command = cells.indexOf("Command");
                    panel = cells.indexOf("Panel (where)");
                } else if (panel >= 0 && !cells.get(panel).matches("-*|—")) {
                    COMMAND.matcher(cells.get(command)).results().forEach(found -> withScreen.add(found.group(1)));
                }
            }

            assertThat(platform.commands.commands.keySet())
                    .as("commands with a screen in docs/parity.md")
                    .isNotEmpty()
                    .allMatch(name -> withScreen.contains(name) || SCREEN_WAITS.contains(name));
        }

        @Test
        void everyCommandHasATranslatedDescription() {
            runtime.setup();
            var english = new BundledTranslations().messages(Texts.ENGLISH);

            assertThat(platform.commands.commands.keySet())
                    .filteredOn(name -> !english.containsKey("controlcore.commands." + name + ".desc"))
                    .isEmpty();
        }

        @Test
        void theWikiShowsEveryOptionalArgumentAsNameEqualsValue() throws IOException {
            runtime.setup();
            List<String> wiki = Files.readAllLines(Path.of("wiki", "Commands.md"));

            for (FakeCommandRegistrar.Registered command : platform.commands.commands.values()) {
                CommandSpec spec = command.spec();
                List<ArgSpec> optional =
                        spec.args().stream().filter(arg -> !arg.required()).toList();
                if (optional.isEmpty()) {
                    continue;
                }
                List<String> lines = wiki.stream()
                        .filter(line -> line.startsWith("|"))
                        .filter(line ->
                                line.contains("`/" + spec.name() + " ") || line.contains("`/" + spec.name() + "`"))
                        .toList();
                assertThat(lines)
                        .as("wiki/Commands.md rows for /%s", spec.name())
                        .isNotEmpty();
                for (String line : lines) {
                    for (ArgSpec arg : optional) {
                        assertThat(line)
                                .as("/%s shows optional %s as --%s=", spec.name(), arg.name(), arg.name())
                                .contains("--" + arg.name() + "=");
                    }
                }
            }
        }

        /** Hytale gives such a text everything up to the end of the line, the {@code --name=value} parts included. */
        @Test
        void noCommandHasOptionalArgumentsAfterATextThatTakesTheRestOfTheLine() {
            runtime.setup();

            assertThat(platform.commands.commands.values())
                    .extracting(FakeCommandRegistrar.Registered::spec)
                    .filteredOn(spec ->
                            spec.args().stream().anyMatch(arg -> arg.required() && arg.type() == ArgType.GREEDY_STRING))
                    .filteredOn(spec -> spec.args().stream().anyMatch(arg -> !arg.required()))
                    .extracting(CommandSpec::name)
                    .isEmpty();
        }

        @Test
        void everyApiMethodIsInTheDoc() throws IOException {
            Set<String> documented = column("API method", API, matcher -> matcher.group(1) + "()." + matcher.group(2));
            Set<String> methods = new TreeSet<>();
            for (Method section : ControlCoreApi.class.getMethods()) {
                Class<?> type = section.getReturnType();
                if (Modifier.isStatic(section.getModifiers())
                        || !type.isInterface()
                        || !type.getPackageName().equals(ControlCoreApi.class.getPackageName())
                        || API_ONLY_SECTIONS.contains(section.getName())) {
                    continue;
                }
                for (Method method : type.getMethods()) {
                    String name = section.getName() + "()." + method.getName();
                    if (!Modifier.isStatic(method.getModifiers())
                            && !method.isSynthetic()
                            && !API_ONLY_METHODS.contains(method.getName())
                            && !API_ONLY.contains(name)) {
                        methods.add(name);
                    }
                }
            }

            assertThat(methods).isNotEmpty();
            assertThat(documented).as("API methods in docs/parity.md").isSubsetOf(methods);
            assertThat(methods).as("API methods").isSubsetOf(documented);
        }

        private static Set<String> column(String header, Pattern pattern, Function<Matcher, String> name)
                throws IOException {
            Set<String> found = new TreeSet<>();
            int index = -1;
            for (String line : Files.readAllLines(DOC)) {
                if (!line.startsWith("|")) {
                    index = -1;
                    continue;
                }
                List<String> cells =
                        Arrays.stream(line.split("\\|")).map(String::strip).toList();
                if (index < 0) {
                    index = cells.indexOf(header);
                    continue;
                }
                if (index < cells.size()) {
                    Matcher matcher = pattern.matcher(cells.get(index));
                    while (matcher.find()) {
                        found.add(name.apply(matcher));
                    }
                }
            }
            return found;
        }
    }

    static class ParityCommandsRuntimeTest extends RuntimeTestBase {

        private PlayerInfo admin;
        private PlayerInfo builder;

        @BeforeEach
        void startUp() {
            platform.modCatalog.add("Test:Base", false);
            platform.modCatalog.add(
                    "Test:Addon", false, new ModDependency("Test:Base", "", false, ModDependency.Status.OK));
            platform.modCatalog.files.put(
                    "Test:Base", List.of(new ModCatalog.ConfigFile("config.json", List.of("{}"))));
            runtime.setup();
            runtime.start();
            admin = platform.players.join("Admin");
            builder = platform.players.join("Builder");
            platform.deniedNodesFor.put(builder.id(), List.of("settings", "admin"));
            platform.connectedPublisher.publish(new PlayerJoined(admin));
            platform.connectedPublisher.publish(new PlayerJoined(builder));
        }

        private static String text(Result<Reply> result) {
            assertThat(result.isSuccess()).as("%s", result).isTrue();
            return result.value().text().orElseThrow();
        }

        private static String code(Result<Reply> result) {
            assertThat(result.isFailure()).as("%s", result).isTrue();
            return result.error().code();
        }

        private Result<Reply> console(String name, Map<String, Object> args) {
            return platform.commands.runAsConsole(name, args);
        }

        @Test
        void modsCanBeInspectedAndTurnedOffOnlyWithConfirmationWhenOthersFollow() {
            assertThat(text(console("cc-mod-info", Map.of("mod", "Base"))))
                    .contains("Base", "Test:Base", "Requires", "Needed by", "Addon", "Hytale");

            assertThat(text(console("cc-mod-off", Map.of("mod", "Test:Base", "confirm", "check"))))
                    .contains("Nothing changed", "Base", "Addon", "/cc-mod-off Test:Base all");
            assertThat(text(console("cc-mod-off", Map.of("mod", "Test:Addon", "confirm", "check"))))
                    .contains("Nothing changed", "no other mod");
            assertThat(platform.modCatalog.mods).allMatch(ModInfo::enabledAfterRestart);

            assertThat(text(console("cc-mod-off", Map.of("mod", "Test:Base", "confirm", "all"))))
                    .contains("Addon");
            assertThat(platform.modCatalog.mods).noneMatch(ModInfo::enabledAfterRestart);

            assertThat(text(console("cc-mod-on", Map.of("mod", "Test:Addon", "confirm", "all"))))
                    .contains("Base");
            assertThat(text(console("cc-mod-configs", Map.of("mod", "Test:Base"))))
                    .contains("config.json", "{}");
            assertThat(code(console("cc-mod-on", Map.of("mod", "Test:Base", "confirm", "yes"))))
                    .isEqualTo("Mods.BadChoice");

            assertThat(code(platform.commands.run(
                            "cc-mod-off", builder, Map.of("mod", "Test:Addon", "confirm", "check"))))
                    .isEqualTo("Mods.Forbidden");
            assertThat(code(platform.commands.run("cc-mod-configs", builder, Map.of("mod", "Test:Base"))))
                    .isEqualTo("Mods.ConfigForbidden");
            assertThat(code(console("cc-mod-info", Map.of("mod", "Nope")))).isEqualTo("Mods.Unknown");
        }

        @Test
        void turningAModToTheStateItIsAlreadyInSaysSoAndRecordsNothing() {
            assertThat(text(console("cc-mod-on", Map.of("mod", "Test:Base", "confirm", "check"))))
                    .isEqualTo("Base is already on after the next restart.");
            assertThat(text(console("cc-mod-on", Map.of("mod", "Test:Base", "confirm", "all"))))
                    .isEqualTo("Base is already on after the next restart.");
            text(console("cc-mod-off", Map.of("mod", "Test:Addon", "confirm", "all")));
            assertThat(text(console("cc-mod-off", Map.of("mod", "Test:Addon", "confirm", "all"))))
                    .isEqualTo("Addon is already off after the next restart.");
            assertThat(text(console("cc-mod-off", Map.of("mod", "Test:Addon", "confirm", "check"))))
                    .isEqualTo("Addon is already off after the next restart.");

            assertThat(ControlCoreApi.get().history().list(Optional.of(HistoryApi.Kind.MOD), "", 0))
                    .hasSize(1);
        }

        @Test
        void aModThatCantChangeHereIsNamedTheRightWayRound() {
            platform.modCatalog.add("OFATech:ControlCore", false);
            platform.modCatalog.setEnabled("OFATech:ControlCore", false);
            platform.modCatalog.add(
                    "Test:Needy", false, new ModDependency("OFATech:ControlCore", "", false, ModDependency.Status.OK));
            platform.modCatalog.setEnabled("Test:Needy", false);
            Result<Reply> on = console("cc-mod-on", Map.of("mod", "Test:Needy", "confirm", "check"));
            assertThat(code(on)).isEqualTo("Mods.Required");
            assertThat(on.error().message().fallbackText())
                    .isEqualTo("Needy needs ControlCore, which can't be turned on here.");

            platform.modCatalog.setEnabled("OFATech:ControlCore", true);
            platform.modCatalog.add("Test:Lib", false);
            platform.modCatalog.mods.replaceAll(mod -> mod.id().equals("OFATech:ControlCore")
                    ? mod.withDependencies(List.of(new ModDependency("Test:Lib", "", false, ModDependency.Status.OK)))
                    : mod);
            Result<Reply> off = console("cc-mod-off", Map.of("mod", "Test:Lib", "confirm", "check"));
            assertThat(code(off)).isEqualTo("Mods.Required");
            assertThat(off.error().message().fallbackText())
                    .isEqualTo("Lib is needed by ControlCore, which can't be turned off here.");
        }

        @Test
        void rulesAreCreatedAndEditedWithThePanelsValidation() {
            String added = text(
                    console(
                            "cc-rule-add",
                            Map.of(
                                    "rule",
                                    "name=Hello; when=join; if=has-permission:vip; do=message-player:Hi {player}; do=toast-player:success:Hey; cooldown=30")));
            assertThat(added).contains("Hello", "hello");
            Rule rule = platform.automationRules.all().getFirst();
            assertThat(rule.actions()).hasSize(2);
            assertThat(rule.cooldownSeconds()).isEqualTo(30);
            assertThat(rule.enabled()).isTrue();

            text(console("cc-rule-edit", Map.of("id", "hello", "changes", "cooldown=60; on=no")));
            Rule edited = platform.automationRules.all().getFirst();
            assertThat(edited.cooldownSeconds()).isEqualTo(60);
            assertThat(edited.enabled()).isFalse();
            assertThat(edited.actions()).hasSize(2);
            assertThat(edited.conditions()).hasSize(1);

            assertThat(code(console(
                            "cc-rule-add", Map.of("rule", "name=Tick; when=every-minutes:5; do=message-player:hi"))))
                    .isEqualTo("Automation.NeedsPlayer");
            assertThat(code(console("cc-rule-add", Map.of("rule", "name=Cron; when=cron:nope; do=message-all:hi"))))
                    .isEqualTo("Automation.InvalidTriggerValue");
            assertThat(code(console("cc-rule-add", Map.of("rule", "name=X; when=join; colour=red"))))
                    .isEqualTo("Automation.BadField");
            assertThat(code(console("cc-rule-add", Map.of("rule", "name=X; when=join; do=explode:now"))))
                    .isEqualTo("Automation.UnknownAction");
            assertThat(code(console("cc-rule-add", Map.of("rule", "name=X; when=join"))))
                    .isEqualTo("Automation.NoAction");
            assertThat(code(console("cc-rule-edit", Map.of("id", "nope", "changes", "on=yes"))))
                    .isEqualTo("Automation.Unknown");
            assertThat(code(platform.commands.run(
                            "cc-rule-add", builder, Map.of("rule", "name=Mine; when=join; do=message-all:hi"))))
                    .isEqualTo("Automation.Forbidden");
            assertThat(platform.automationRules.all()).hasSize(1);
        }

        @Test
        void ruleToastsAndWarningsWithNoTextSayWhereItIsMissing() {
            Result<Reply> toast =
                    console("cc-rule-add", Map.of("rule", "name=T; when=join; do=toast-all:success:Title|"));
            assertThat(code(toast)).isEqualTo("Notify.EmptyText");
            assertThat(toast.error().message().fallbackText()).isEqualTo("Write the message after 'success:Title|'.");

            Result<Reply> warning =
                    console("cc-rule-add", Map.of("rule", "name=W; when=join; do=warning-all:error:|5"));
            assertThat(code(warning)).isEqualTo("Notify.EmptyText");
            assertThat(warning.error().message().fallbackText()).isEqualTo("Write the message after 'error:'.");

            text(console("cc-rule-add", Map.of("rule", "name=Ok; when=join; do=warning-all:error:Closing|5")));
            assertThat(platform.automationRules.all()).hasSize(1);
        }

        @Test
        void onlyAdminsChangeAProfileOnceItIsOne() {
            text(platform.commands.run("cc-snapshot-save", admin, Map.of("name", "weekend", "parts", "config")));

            assertThat(text(platform.commands.run("cc-profile-mark", builder, Map.of("snapshot", "weekend"))))
                    .contains("weekend");
            assertThat(platform.snapshots.find("weekend").orElseThrow().profile())
                    .isTrue();
            assertThat(code(platform.commands.run("cc-profile-unmark", builder, Map.of("profile", "weekend"))))
                    .isEqualTo("Snapshots.ProfileReplace");

            assertThat(text(console("cc-profile-unmark", Map.of("profile", "weekend"))))
                    .contains("weekend");
            assertThat(platform.snapshots.find("weekend").orElseThrow().profile())
                    .isFalse();
        }

        @Test
        void configKeysAreListedPerWorldAndFiltered() {
            assertThat(text(console("cc-configs", Map.of())))
                    .contains("server:server-name", "LIVE", "RESTART", "READ-ONLY")
                    .doesNotContain("world:");
            assertThat(text(console("cc-configs", Map.of("world", "default", "search", "pvp"))))
                    .contains("world:default.is-pvp-enabled")
                    .doesNotContain("server:");
            assertThat(code(console("cc-configs", Map.of("world", "moon")))).isEqualTo("ServerConfig.UnknownWorld");
            assertThat(code(platform.commands.run("cc-configs", builder, Map.of())))
                    .isEqualTo("ServerConfig.NoneVisible");
        }

        @Test
        void changesToAHiddenModAreLeftOutOfTheHistoryOfThoseWhoCantSeeIt() {
            text(console("cc-mod-off", Map.of("mod", "Test:Base", "confirm", "all")));
            text(console("cc-set", Map.of("id", "controlcore:mods-hidden", "value", "Test:Addon")));
            HistoryApi history = ControlCoreApi.get().history();

            assertThat(history.list(Optional.of(HistoryApi.Kind.MOD), "", 0)).hasSize(2);
            assertThat(history.actingFor(builder.id()).list(Optional.of(HistoryApi.Kind.MOD), "", 0))
                    .extracting(HistoryApi.Change::target)
                    .containsExactly("Test:Base");
        }

        @Test
        void historyLeavesOutSettingsTheViewerCantSeeBeforeTakingTheNewest() {
            text(console("cc-mod-off", Map.of("mod", "Test:Addon", "confirm", "all")));
            text(console("cc-set", Map.of("id", "server:server-name", "value", "Renamed")));
            text(console("cc-set", Map.of("id", "controlcore:mods-hidden", "value", "Nothing")));
            HistoryApi history = ControlCoreApi.get().history();
            assertThat(history.list(Optional.empty(), "", 0)).hasSize(3);
            long config =
                    history.list(Optional.empty(), "server-name", 0).getFirst().id();

            platform.commands.run(COMMAND, builder, Map.of());
            HistoryView view = platform.controlPanel.lastContent.history().orElseThrow();
            assertThat(view.entries(1)).extracting(HistoryView.Entry::target).containsExactly("Test:Addon");
            assertThat(view.total()).isEqualTo(1);
            assertThat(view.targets()).containsExactly("Test:Addon");
            assertThat(code(view.rollback(config).map(Reply::of))).isEqualTo("History.Unknown");
            assertThat(history.actingFor(builder.id()).list(Optional.empty(), "", 0))
                    .extracting(HistoryApi.Change::target)
                    .containsExactly("Test:Addon");
            assertThat(code(history.actingFor(builder.id()).rollback(config).map(Reply::of)))
                    .isEqualTo("History.Unknown");
        }

        @Test
        void restartPendingListsWhatWaits() {
            assertThat(text(console("cc-restart-pending", Map.of()))).contains("Nothing");
            console("cc-set", Map.of("id", "server:backup.enabled", "value", "true"));
            console("cc-mod-off", Map.of("mod", "Test:Addon", "confirm", "all"));

            assertThat(text(console("cc-restart-pending", Map.of()))).contains("Addon");
            assertThat(code(platform.commands.run("cc-restart-pending", builder, Map.of())))
                    .isEqualTo("ServerConfig.Forbidden");
        }

        @Test
        void restoringDefaultsNeedsConfirmAndSavesASnapshotFirst() {
            text(console("cc-set", Map.of("id", "server:server-name", "value", "Renamed")));

            assertThat(text(console(
                            "cc-restore-defaults",
                            Map.of("section", "server-configs", "step", "check", "search", "name"))))
                    .contains("1 row(s)", "snapshot");
            assertThat(code(console("cc-restore-defaults", Map.of("section", "server-configs", "step", "now"))))
                    .isEqualTo("Defaults.Confirm");
            assertThat(text(console("cc-get", Map.of("id", "server:server-name"))))
                    .contains("Renamed");

            assertThat(text(console(
                            "cc-restore-defaults",
                            Map.of("section", "server-configs", "step", "confirm", "search", "name"))))
                    .contains("1 row(s)");
            assertThat(text(console("cc-get", Map.of("id", "server:server-name"))))
                    .doesNotContain("Renamed");
            assertThat(platform.snapshots.all())
                    .anyMatch(snapshot -> snapshot.name().contains("defaults"));

            assertThat(code(console("cc-restore-defaults", Map.of("section", "prefs", "step", "confirm"))))
                    .isEqualTo("Commands.PlayersOnly");
            assertThat(code(platform.commands.run(
                            "cc-restore-defaults", builder, Map.of("section", "permissions", "step", "check"))))
                    .isEqualTo("Defaults.Forbidden");
            assertThat(code(console("cc-restore-defaults", Map.of("section", "everything", "step", "check"))))
                    .isEqualTo("Defaults.UnknownSection");
        }

        @Test
        void thePanelRestoresTheSameWayThroughItsDefaultsView() {
            platform.commands.run(
                    "cc-pref", builder, Map.of("id", "controlcore:panel-start-tab", "value", "mod settings"));
            platform.commands.run("prefs", builder, Map.of());
            DefaultsView defaults = platform.controlPanel.lastContent.defaults();

            assertThat(defaults.count(DefaultsView.Section.PREFS, id -> true)).isEqualTo(1);
            assertThat(defaults.savesFirst(DefaultsView.Section.PREFS)).isFalse();
            assertThat(defaults.restore(DefaultsView.Section.PREFS, id -> true).value())
                    .contains("1 row(s)");
            assertThat(defaults.count(DefaultsView.Section.PREFS, id -> true)).isZero();
        }

        @Test
        void hudToastsAndWarningsFromCommands() {
            assertThat(code(console("cc-hud", Map.of("action", "hide")))).isEqualTo("Commands.PlayersOnly");
            text(platform.commands.run("cc-hud", admin, Map.of("action", "toggle")));
            assertThat(ControlCoreApi.get().huds().isHidden(admin.id())).isTrue();
            text(platform.commands.run("cc-hud", admin, Map.of("action", "show")));
            assertThat(ControlCoreApi.get().huds().isHidden(admin.id())).isFalse();

            assertThat(text(console("cc-toast", Map.of("target", "Builder", "style", "success", "text", "Hi|there"))))
                    .contains("Builder");
            assertThat(overlay(builder).toasts()).extracting(Overlay.Line::text).containsExactly("there");
            assertThat(code(console("cc-toast", Map.of("target", "everyone", "style", "loud", "text", "x"))))
                    .isEqualTo("Notify.BadStyle");

            text(console("cc-warn", Map.of("target", "everyone", "seconds", 0, "text", "warning: Restart soon")));
            assertThat(overlay(builder).warnings())
                    .extracting(Overlay.Line::text)
                    .containsExactly("Restart soon");
            text(console("cc-warn-clear", Map.of("target", "everyone")));
            assertThat(overlay(builder).warnings()).isEmpty();
            text(console("cc-warn", Map.of("target", "admins", "seconds", 30, "text", "Only you")));
            assertThat(overlay(admin).warnings()).extracting(Overlay.Line::text).containsExactly("Only you");
            assertThat(overlay(builder).warnings()).isEmpty();

            assertThat(code(platform.commands.run(
                            "cc-toast", builder, Map.of("target", "everyone", "style", "info", "text", "x"))))
                    .isEqualTo("Notify.Forbidden");
            assertThat(code(console("cc-warn", Map.of("target", "Nobody", "seconds", 0, "text", "x"))))
                    .isEqualTo("Notify.NotOnline");
            assertThat(code(console("cc-warn", Map.of("target", "everyone", "seconds", -1, "text", "x"))))
                    .isEqualTo("Notify.InvalidSeconds");
        }

        @Test
        void clearingAWarningSaysWhatIsLeftAndEmptyTextsAreRefused() {
            assertThat(code(console("cc-warn-clear", Map.of("target", "Builder"))))
                    .isEqualTo("Notify.NothingToClear");

            text(console("cc-warn", Map.of("target", "everyone", "seconds", 0, "text", "For all")));
            text(console("cc-warn", Map.of("target", "Builder", "seconds", 0, "text", "For you")));
            assertThat(text(console("cc-warn-clear", Map.of("target", "Builder"))))
                    .contains("/cc-warn-clear everyone");
            assertThat(console("cc-warn-clear", Map.of("target", "Builder"))
                            .error()
                            .description())
                    .contains("/cc-warn-clear everyone");
            text(console("cc-warn-clear", Map.of("target", "everyone")));
            assertThat(code(console("cc-warn-clear", Map.of("target", "everyone"))))
                    .isEqualTo("Notify.NothingToClear");

            assertThat(console("cc-toast", Map.of("target", "Builder", "style", "info", "text", "Title|"))
                            .error()
                            .description())
                    .contains("after 'Title|'");
            assertThat(console("cc-warn", Map.of("target", "Builder", "seconds", 0, "text", "warning:"))
                            .error()
                            .description())
                    .contains("after 'warning:'");
            assertThat(code(console("cc-toast", Map.of("target", "Builder", "style", "info", "text", "x".repeat(201)))))
                    .isEqualTo("Notify.InvalidText");
        }

        private Overlay overlay(PlayerInfo player) {
            return platform.overlay.shown.get(player.id());
        }
    }

    static class ParityEdgesRuntimeTest extends RuntimeTestBase {

        private static final String WELCOME = "controlcore:welcome-message";
        private static final String DAYS = "controlcore:history-days";
        private static final SettingId START_TAB = SettingId.of("controlcore:panel-start-tab");

        private PlayerInfo admin;
        private PlayerInfo keeper;

        @BeforeEach
        void startUp() {
            runtime.setup();
            runtime.start();
            admin = platform.players.join("Admin");
            keeper = platform.players.join("Keeper");
            platform.deniedNodesFor.put(keeper.id(), new ArrayList<>(List.of("settings", "admin", "staff.secret")));
        }

        private static String text(Result<Reply> result) {
            assertThat(result.isSuccess()).as("%s", result).isTrue();
            return result.value().text().orElse("");
        }

        private Result<Reply> console(String name, Map<String, Object> args) {
            return platform.commands.runAsConsole(name, args);
        }

        private String config(String path) {
            return platform.serverConfig.entry(path).orElseThrow().value();
        }

        @Test
        void restoringOneWorldLeavesTheServerRowsAndOtherRowsAlone() {
            text(console("cc-set", Map.of("id", "server:server-name", "value", "Renamed")));
            text(console("cc-set", Map.of("id", "world:default.is-pvp-enabled", "value", "true")));

            text(console("cc-restore-defaults", Map.of("section", "world:default", "step", "confirm")));

            assertThat(platform.worlds.values.get("default").get("IsPvpEnabled"))
                    .isEqualTo("false");
            assertThat(config("ServerName")).isEqualTo("Renamed");
        }

        @Test
        void restoringServerConfigsLeavesWorldRowsAndRowsOutsideTheSearch() {
            text(console("cc-set", Map.of("id", "server:server-name", "value", "Renamed")));
            text(console("cc-set", Map.of("id", "server:max-view-radius", "value", "12")));
            text(console("cc-set", Map.of("id", "world:default.is-pvp-enabled", "value", "true")));

            text(console(
                    "cc-restore-defaults",
                    Map.of("section", "server-configs", "step", "confirm", "search", "server name")));

            assertThat(config("ServerName")).isEqualTo("Hytale Server");
            assertThat(config("MaxViewRadius")).isEqualTo("12");
            assertThat(platform.worlds.values.get("default").get("IsPvpEnabled"))
                    .isEqualTo("true");
        }

        @Test
        void theCommandsSearchIsThePanelsSearch() {
            text(console("cc-set", Map.of("id", "server:server-name", "value", "Renamed")));
            text(console("cc-set", Map.of("id", "server:max-view-radius", "value", "12")));

            assertThat(text(console("cc-configs", Map.of("search", "-name is:changed"))))
                    .contains("server:max-view-radius")
                    .doesNotContain("server:server-name");
            text(console(
                    "cc-restore-defaults", Map.of("section", "server-configs", "step", "confirm", "search", "-name")));

            assertThat(config("ServerName")).isEqualTo("Renamed");
            assertThat(config("MaxViewRadius")).isNotEqualTo("12");
        }

        @Test
        void anUnknownWorldIsRefusedBeforeAnythingChanges() {
            text(console("cc-set", Map.of("id", "server:server-name", "value", "Renamed")));

            Result<Reply> result = console("cc-restore-defaults", Map.of("section", "world:moon", "step", "confirm"));

            assertThat(result.isFailure()).isTrue();
            assertThat(result.error().code()).isEqualTo("ServerConfig.UnknownWorld");
            assertThat(config("ServerName")).isEqualTo("Renamed");
        }

        @Test
        void aNonAdminRestoringModSettingsOnlyResetsRowsTheyMayEdit() {
            text(platform.commands.run("cc-perm", admin, Map.of("target", DAYS, "side", "both", "node", "everyone")));
            text(platform.commands.run("cc-set", admin, Map.of("id", WELCOME, "value", "Kept hello")));
            text(platform.commands.run("cc-set", admin, Map.of("id", DAYS, "value", "40")));
            text(platform.commands.run(
                    "cc-perm", admin, Map.of("target", WELCOME, "side", "both", "node", "staff.secret")));

            text(platform.commands.run(
                    "cc-restore-defaults", keeper, Map.of("section", "mod-settings", "step", "confirm")));

            assertThat(text(platform.commands.run("cc-get", admin, Map.of("id", WELCOME))))
                    .contains("Kept hello");
            assertThat(text(platform.commands.run("cc-get", admin, Map.of("id", DAYS))))
                    .doesNotContain("40");
        }

        @Test
        void leavingForgetsHeldKeysAndJoiningOrLeavingDoesNotFlushPlayerData() {
            int flushes = platform.playerData.flushes;

            platform.connectedPublisher.publish(new PlayerJoined(keeper));
            platform.connectedPublisher.publish(new PlayerLeft(keeper));

            assertThat(platform.input.forgotten).containsExactly(keeper.id());
            assertThat(platform.playerData.flushes).isEqualTo(flushes);
            assertThat(platform.playerData.get(keeper.id(), "session.last-seen"))
                    .isPresent();
        }

        @Test
        void aSnapshotsPlayerRestoringThePlayersPartDoesNotRewriteAnAdminsPreferences() {
            text(platform.commands.run("cc-pref", admin, Map.of("id", START_TAB.toString(), "value", "mod settings")));
            text(platform.commands.run("cc-snapshot-save", admin, Map.of("name", "prefs", "parts", "players")));
            text(platform.commands.run("cc-pref-reset", admin, Map.of("id", START_TAB.toString())));
            String before = ControlCoreApi.get()
                    .settings()
                    .read(START_TAB, Optional.of(admin.id()))
                    .value()
                    .value();

            platform.commands.run("cc-snapshot-restore", keeper, Map.of("name", "prefs"));

            assertThat(ControlCoreApi.get()
                            .settings()
                            .read(START_TAB, Optional.of(admin.id()))
                            .value()
                            .value())
                    .isEqualTo(before);
        }
    }

    static class ParityGapsRuntimeTest extends RuntimeTestBase {

        private PlayerInfo admin;
        private PlayerInfo builder;

        @BeforeEach
        void startUp() {
            runtime.setup();
            runtime.start();
            admin = platform.players.join("Admin");
            builder = platform.players.join("Builder");
            platform.deniedNodesFor.put(builder.id(), List.of("settings", "admin"));
            platform.connectedPublisher.publish(new PlayerJoined(admin));
            platform.connectedPublisher.publish(new PlayerJoined(builder));
        }

        @Test
        void aBuiltInProfileCanBePreviewedWithoutChangingAnything() {
            text(console("cc-set", Map.of("id", "world:default.is-pvp-enabled", "value", "false")));

            assertThat(text(console("cc-profile-preview", Map.of("profile", "@pvp"))))
                    .startsWith("Switching to PvP changes");
            assertThat(platform.worlds.values.get("default").get("IsPvpEnabled"))
                    .isEqualTo("false");
            assertThat(platform.snapshots.snapshots).doesNotContainKey("before-pvp");

            assertThat(code(console("cc-profile-preview", Map.of("profile", "nothing"))))
                    .isEqualTo("Snapshots.Unknown");
            platform.deniedNodesFor.put(builder.id(), List.of("settings", "admin", "snapshots"));
            assertThat(code(platform.commands.run("cc-profile-preview", builder, Map.of("profile", "@pvp"))))
                    .isEqualTo("Snapshots.Forbidden");
        }

        @Test
        void playersAreListedWithThePanelsFiltersAndACap() {
            text(console("cc-mute", Map.of("player", "Builder", "length", "30m")));

            assertThat(text(console("cc-players", Map.of()))).contains("Admin", "Builder");
            assertThat(text(console("cc-players", Map.of("filter", "muted"))))
                    .contains(
                            "Builder",
                            "[Muted]",
                            builder.id().value().toString().substring(0, 8))
                    .doesNotContain("Admin");
            assertThat(text(console("cc-players", Map.of("filter", "everyone", "search", "adm"))))
                    .contains("Admin")
                    .doesNotContain("Builder");
            assertThat(text(console("cc-players", Map.of("filter", "frozen")))).isEqualTo("No players match.");
            assertThat(code(console("cc-players", Map.of("filter", "loud")))).isEqualTo("Players.BadChoice");

            for (int i = 0; i < 25; i++) {
                platform.players.join("Guest" + i);
            }
            String all = text(console("cc-players", Map.of("filter", "online")));
            assertThat(all).contains("(27)", "and 7 more");
            assertThat(all.lines()).hasSize(1 + 20 + 1);

            platform.deniedNodesFor.put(
                    builder.id(),
                    net.ofatech.controlcore.fakes.FakePlatform.andActionNodes(
                            List.of("settings", "admin", "players", "bans")));
            assertThat(code(platform.commands.run("cc-players", builder, Map.of())))
                    .isEqualTo("Players.Forbidden");
        }

        @Test
        void theApiReachesOnlyTheAdmins() {
            var notifications = ControlCoreApi.get().notifications();

            notifications.toastAdmins("Staff", "Backup done", ToastLevel.INFO, 5);
            notifications.warningAdmins("backup", "Backup running", ToastLevel.WARNING, 0);

            assertThat(overlay(admin).toasts()).extracting(Overlay.Line::text).containsExactly("Backup done");
            assertThat(overlay(admin).warnings()).extracting(Overlay.Line::text).containsExactly("Backup running");
            assertThat(platform.overlay.shown.get(builder.id()))
                    .satisfiesAnyOf(
                            overlay -> assertThat(overlay).isNull(),
                            overlay -> assertThat(overlay.toasts().isEmpty()
                                            && overlay.warnings().isEmpty())
                                    .isTrue());

            notifications.clearWarningAdmins("backup");
            assertThat(overlay(admin).warnings()).isEmpty();
        }

        @Test
        void historyCanBeFilteredByKind() {
            text(console("cc-set", Map.of("id", "controlcore:welcome-message", "value", "Hello")));
            text(console("cc-set", Map.of("id", "world:default.is-pvp-enabled", "value", "true")));

            assertThat(text(console("cc-history", Map.of("kind", "settings")))).contains("Hello");
            assertThat(text(console("cc-history", Map.of("kind", "worlds")))).doesNotContain("Hello");
            assertThat(text(console("cc-history", Map.of("kind", "bans")))).isEqualTo("No changes match.");
            assertThat(code(console("cc-history", Map.of("kind", "weather")))).isEqualTo("History.BadKind");
        }

        private Result<Reply> console(String name, Map<String, Object> args) {
            return platform.commands.runAsConsole(name, args);
        }

        private Overlay overlay(PlayerInfo player) {
            return platform.overlay.shown.get(player.id());
        }

        private static String text(Result<Reply> result) {
            assertThat(result.isSuccess()).as("%s", result).isTrue();
            return result.value().text().orElseThrow();
        }

        private static String code(Result<Reply> result) {
            assertThat(result.isFailure()).as("%s", result).isTrue();
            return result.error().code();
        }
    }
}
