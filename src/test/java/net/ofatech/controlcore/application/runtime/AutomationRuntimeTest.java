package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import net.ofatech.controlcore.api.ActionContext;
import net.ofatech.controlcore.api.AutomationAction;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.automation.ActionKind;
import net.ofatech.controlcore.domain.model.automation.AutomationView;
import net.ofatech.controlcore.domain.model.automation.Rule;
import net.ofatech.controlcore.domain.model.automation.Trigger;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.ports.system.ServerHealth;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AutomationRuntimeTest extends RuntimeTestBase {

    private static final String WELCOME = "controlcore:welcome-message";

    private PlayerInfo admin;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
    }

    @Test
    void joinRulesGreetAndFirstJoinOnlyOnce() {
        save(form("Hello", "join", "", "none", "", "message-player", "Hi {player}, {online} online", "none", "", ""));
        save(form("New", "first-join", "", "none", "", "message-all", "Welcome {player}!", "none", "", ""));
        PlayerInfo bob = platform.players.join("Bob");

        platform.connectedPublisher.publish(new PlayerJoined(bob));

        assertThat(platform.messenger.textsTo(bob.id())).contains("Hi Bob, 2 online");
        assertThat(platform.messenger.broadcasts).containsExactly("Welcome Bob!");

        platform.connectedPublisher.publish(new PlayerLeft(bob));
        platform.players.leave(bob);
        platform.players.join("Bob");
        platform.connectedPublisher.publish(new PlayerJoined(bob));

        assertThat(platform.messenger.broadcasts).hasSize(1);
        assertThat(ControlCoreApi.get().sessions().find(bob.id())).hasValueSatisfying(session -> {
            assertThat(session.name()).isEqualTo("Bob");
            assertThat(session.online()).isTrue();
        });
    }

    @Test
    void aPlayerNameThatLooksLikeAPlaceholderIsShownAsItIs() {
        save(form("Hello", "join", "", "none", "", "message-player", "Hi {player}, {online} online", "none", "", ""));
        PlayerInfo odd = platform.players.join("{online}");

        platform.connectedPublisher.publish(new PlayerJoined(odd));

        assertThat(platform.messenger.textsTo(odd.id())).contains("Hi {online}, 2 online");
    }

    @Test
    void aRuleThatCouldNotBeSavedIsReportedAndNotKept() {
        save(form("Hello", "join", "", "none", "", "message-player", "Hi", "none", "", ""));
        platform.automationRules.failWrites = true;

        Result<String> saved =
                view().save(Optional.empty(), form("Bye", "join", "", "none", "", "message-player", "Bye", ""));
        Result<String> removed = view().remove("hello");

        assertThat(saved.error().code()).isEqualTo("Storage.NotSaved");
        assertThat(removed.error().code()).isEqualTo("Storage.NotSaved");
        assertThat(platform.automationRules.rules).extracting(rule -> rule.id()).containsExactly("hello");
    }

    @Test
    void toastAndWarningTextsLongerThanTheHudShowsAreRefused() {
        String tooLong = "x".repeat(201);

        for (String kind : List.of("toast-all", "toast-player", "warning-all")) {
            Result<String> saved =
                    view().save(Optional.empty(), form("Long", "join", "", "none", "", kind, tooLong, ""));
            assertThat(saved.error().code()).as(kind).isEqualTo("Notify.InvalidText");
        }
        assertThat(view().save(Optional.empty(), form("Long", "join", "", "none", "", "message-all", tooLong, ""))
                        .isSuccess())
                .isTrue();
    }

    @Test
    void timersWaitForTheirPeriod() {
        save(form(
                "Vote",
                "every-minutes",
                "10",
                "none",
                "",
                "message-all",
                "Vote for us!",
                "title-all",
                "Vote | now",
                ""));

        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).isEmpty();

        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(10));
        platform.scheduler.runAll();

        assertThat(platform.messenger.broadcasts).containsExactly("Vote for us!");
        assertThat(platform.messenger.titles).containsExactly("all: Vote | now");
    }

    @Test
    void aTpsRuleFiresOnceEachTimeAWorldFallsBelowAndAgainWhenAWorldThatWentIsBackBelow() {
        save(form("Lag", "tps-below", "15", "none", "", "message-all", "Lag {tps}", "none", "", "0"));
        var dungeon = new ServerHealth.WorldHealth("dungeon", 0, 10, 30, 100.0, 100.0, true, false, 0);
        platform.health.worlds.add(dungeon);

        platform.scheduler.runAll();
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).containsExactly("Lag 10");

        platform.health.worlds.clear();
        platform.scheduler.runAll();
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(6));
        platform.health.worlds.add(dungeon);
        platform.scheduler.runAll();

        assertThat(platform.messenger.broadcasts).containsExactly("Lag 10", "Lag 10");
    }

    @Test
    void aTpsRuleFiresAgainWhenTheSameWorldRecoversAndFallsAgain() {
        save(form("Lag", "tps-below", "15", "none", "", "message-all", "Lag {tps}", "none", "", "0"));
        platform.health.worlds.add(new ServerHealth.WorldHealth("dungeon", 0, 10, 30, 100.0, 100.0, true, false, 0));
        platform.scheduler.runAll();

        platform.health.worlds.set(0, new ServerHealth.WorldHealth("dungeon", 0, 10, 30, 33.0, 33.0, true, false, 0));
        platform.scheduler.runAll();
        platform.health.worlds.set(0, new ServerHealth.WorldHealth("dungeon", 0, 10, 30, 100.0, 100.0, true, false, 0));
        platform.scheduler.runAll();

        assertThat(platform.messenger.broadcasts).containsExactly("Lag 10", "Lag 10");
    }

    @Test
    void conditionsAndCooldownsFilterRuns() {
        save(form("Staff", "join", "", "has-permission", "staff", "message-player", "Hi staff", "none", "", "120"));
        PlayerInfo bob = platform.players.join("Bob");

        platform.deniedNodes.add("staff");
        platform.connectedPublisher.publish(new PlayerJoined(bob));
        assertThat(platform.messenger.textsTo(bob.id())).doesNotContain("Hi staff");

        platform.deniedNodes.remove("staff");
        platform.connectedPublisher.publish(new PlayerLeft(bob));
        platform.players.leave(bob);
        platform.connectedPublisher.publish(new PlayerJoined(bob));
        platform.connectedPublisher.publish(new PlayerLeft(bob));
        platform.connectedPublisher.publish(new PlayerJoined(bob));

        assertThat(platform.messenger.textsTo(bob.id()).stream().filter("Hi staff"::equals))
                .hasSize(1);
    }

    @Test
    void settingActionsAreRecordedAndDoNotLoop() {
        save(form(
                "Echo",
                "setting-changed",
                WELCOME,
                "none",
                "",
                "set-setting",
                WELCOME + "=Changed: {value}",
                "none",
                "",
                "0"));

        run("cc-set", Map.of("id", WELCOME, "value", "Hi"));

        assertThat(value(WELCOME)).isEqualTo("Changed: Hi");
        assertThat(platform.changeLog.records)
                .filteredOn(record -> record.source() == ChangeRecord.Source.AUTOMATION)
                .singleElement()
                .satisfies(record -> assertThat(record.actor().name()).contains("Echo"));
    }

    @Test
    void modsOfferActionsAndTriggers() {
        AtomicReference<ActionContext> received = new AtomicReference<>();
        ControlCoreApi api = ControlCoreApi.get();
        api.actions()
                .register(AutomationAction.of("arena", "reward")
                        .displayName("Reward")
                        .run(received::set));
        api.actions().registerTrigger("arena", "won", "A match is won");
        save(form("Win", "mod-trigger", "arena:won", "none", "", "mod-action", "arena:reward {arena}", "none", "", ""));

        api.actions().fire("arena", "won", Optional.of(admin.id()), Map.of("arena", "Lava"));

        assertThat(received.get().value()).isEqualTo("Lava");
        assertThat(received.get().player()).contains(admin.id());
        assertThat(reply("cc-rules", Map.of()))
                .contains("arena:reward")
                .contains("arena:won")
                .contains("win");
    }

    @Test
    void aModActionMayWaitForAnotherThreadThatRunsARule() {
        ControlCoreApi api = ControlCoreApi.get();
        List<Boolean> answers = new ArrayList<>();
        api.actions().register(AutomationAction.of("arena", "count").run(context -> {}));
        api.actions()
                .register(AutomationAction.of("arena", "wait")
                        .run(context -> answers.add(CompletableFuture.supplyAsync(() -> {
                                    api.actions().fire("arena", "inner", Optional.empty(), Map.of());
                                    return true;
                                })
                                .completeOnTimeout(false, 5, TimeUnit.SECONDS)
                                .join())));
        api.actions().registerTrigger("arena", "outer", "Outer");
        api.actions().registerTrigger("arena", "inner", "Inner");
        save(form("Outer", "mod-trigger", "arena:outer", "none", "", "mod-action", "arena:wait", "none", "", ""));
        save(form("Inner", "mod-trigger", "arena:inner", "none", "", "mod-action", "arena:count", "none", "", ""));

        api.actions().fire("arena", "outer", Optional.empty(), Map.of());

        assertThat(answers).containsExactly(true);
    }

    @Test
    void modActionsRunOutsideEveryLockWhateverSetsThemOff() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "note").run(context -> {
                    ran.add(context.rule());
                    platform.noteLocks("mod action of " + context.rule());
                }));
        save(form("Timer", "every-minutes", "10", "none", "", "mod-action", "arena:note", "none", "", ""));
        save(form("Started", "restart-started", "", "none", "", "mod-action", "arena:note", "none", "", ""));
        save(form("Stopping", "server-stopping", "", "none", "", "mod-action", "arena:note", "none", "", ""));

        platform.scheduler.runAll();
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(10));
        platform.scheduler.runAll();
        ControlCoreApi.get().server().restart(Duration.ofSeconds(10), "");
        platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(10));
        platform.scheduler.runAll();

        assertThat(ran).containsExactly("Timer", "Started", "Stopping");
    }

    @Test
    void aFailingModActionDoesNotCostTheOtherTimedRulesTheirTurn() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi api = ControlCoreApi.get();
        api.actions().register(AutomationAction.of("arena", "broken").run(context -> {
            throw new IllegalStateException("broken mod");
        }));
        api.actions().register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save(form("Broken", "every-minutes", "10", "none", "", "mod-action", "arena:broken", "none", "", ""));
        save(form("Fine", "every-minutes", "10", "none", "", "mod-action", "arena:note", "none", "", ""));

        platform.scheduler.runAll();
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(10));
        platform.scheduler.runAll();

        assertThat(ran).containsExactly("Fine");
    }

    @Test
    void badFormsAreRefusedAndCommandsManageRules() {
        assertThat(view().save(Optional.empty(), form("", "join", "", "none", "", "message-all", "x", "none", "", ""))
                        .error()
                        .code())
                .isEqualTo("Automation.InvalidName");
        assertThat(view().save(
                                Optional.empty(),
                                form("T", "daily-at", "25:00", "none", "", "message-all", "x", "none", "", ""))
                        .error()
                        .code())
                .isEqualTo("Automation.InvalidTriggerValue");
        assertThat(view().save(Optional.empty(), form("T", "join", "", "none", "", "profile", "@nope", "none", "", ""))
                        .error()
                        .code())
                .isEqualTo("Automation.InvalidActionValue");
        save(form("Ping", "join", "", "none", "", "message-all", "ping", "none", "", ""));

        assertThat(reply("cc-rule-test", Map.of("rule", "ping"))).contains("1");
        assertThat(platform.messenger.broadcasts).containsExactly("ping");
        assertThat(reply("cc-rule-toggle", Map.of("rule", "PING"))).contains("off");
        platform.connectedPublisher.publish(new PlayerJoined(platform.players.join("Eve")));
        assertThat(platform.messenger.broadcasts).hasSize(1);
        assertThat(reply("cc-rule-remove", Map.of("rule", "ping"))).contains("Ping");
        assertThat(platform.automationRules.rules).isEmpty();
    }

    @Test
    void cronRulesRunOncePerMatchingMinuteAndKeepActionOrder() {
        save(form(
                "Cron",
                "cron",
                "*/5 * * * *",
                "none",
                "",
                "message-all",
                "first",
                "message-all",
                "second",
                "message-admins",
                "third",
                ""));
        assertThat(platform.automationRules.rules.getFirst().actions())
                .extracting(action -> action.value())
                .containsExactly("first", "second", "third");

        platform.clock.now = java.time.Instant.parse("2026-10-18T12:05:00Z");
        platform.scheduler.runAll();
        platform.scheduler.runAll();
        platform.clock.now = java.time.Instant.parse("2026-10-18T12:06:00Z");
        platform.scheduler.runAll();

        assertThat(platform.messenger.broadcasts).containsExactly("first", "second");
        assertThat(view().list().getFirst().summary()).contains(":10");
    }

    @Test
    void playerActionsNeedAPlayerTrigger() {
        var refused = view().save(
                        Optional.empty(), form("Timer", "every-minutes", "30", "none", "", "message-player", "hi", ""));

        assertThat(refused.error().code()).isEqualTo("Automation.NeedsPlayer");
        assertThat(view().save(
                                Optional.empty(),
                                form("Bad cron", "cron", "61 * * * *", "none", "", "message-all", "x", ""))
                        .error()
                        .code())
                .isEqualTo("Automation.InvalidTriggerValue");
    }

    @Test
    void aMessagePlaceholderInAServerCommandIsRefused() {
        assertThat(view().save(
                                Optional.empty(),
                                form("X", "join", "", "none", "", "command-server", "say {message}", "none", "", ""))
                        .error()
                        .code())
                .isEqualTo("Automation.UnsafePlaceholder");
    }

    @Test
    void aWordPlaceholderInAPlayerCommandIsRefused() {
        assertThat(view().save(
                                Optional.empty(),
                                form("X", "join", "", "none", "", "command-player", "tell {word}", "none", "", ""))
                        .error()
                        .code())
                .isEqualTo("Automation.UnsafePlaceholder");
    }

    @Test
    void aMessagePlaceholderInASetSettingIsRefused() {
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "join",
                                        "",
                                        "none",
                                        "",
                                        "set-setting",
                                        "server:motd={message}",
                                        "none",
                                        "",
                                        ""))
                        .error()
                        .code())
                .isEqualTo("Automation.UnsafePlaceholder");
    }

    @Test
    void aWordPlaceholderInAModActionIsRefused() {
        assertThat(view().save(
                                Optional.empty(),
                                form("X", "join", "", "none", "", "mod-action", "arena:reward {word}", "none", "", ""))
                        .error()
                        .code())
                .isEqualTo("Automation.UnsafePlaceholder");
    }

    @Test
    void aModTriggerRuleMayUseAPlayerPlaceholderInACommand() {
        ControlCoreApi.get().actions().registerTrigger("arena", "won", "A match is won");
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "mod-trigger",
                                        "arena:won",
                                        "none",
                                        "",
                                        "command-server",
                                        "say {message}",
                                        "none",
                                        "",
                                        ""))
                        .isSuccess())
                .isTrue();
    }

    @Test
    void anOldRuleWithAnUnsafePlaceholderStillLoadsAndRunsButCannotBeSavedAgain() {
        // An older version saved this rule; the store does not re-validate on read.
        platform.automationRules.rules.add(new Rule(
                "old",
                "Old",
                true,
                Trigger.JOIN,
                "",
                List.of(),
                List.of(new Rule.Action(ActionKind.COMMAND_SERVER, "say {message}")),
                0,
                0L));
        PlayerInfo bob = platform.players.join("Bob");
        platform.connectedPublisher.publish(new PlayerJoined(bob));

        assertThat(platform.commandRunner.runs).extracting(run -> run.command()).contains("say {message}");

        // Saving any other rule keeps the old one in the file.
        save(form("New", "join", "", "none", "", "message-all", "hi", "none", "", ""));
        assertThat(platform.automationRules.rules).extracting(rule -> rule.id()).contains("old", "new");

        // The old rule cannot be saved again: editing it refuses.
        assertThat(view().save(
                                Optional.of("old"),
                                form("Old", "join", "", "none", "", "command-server", "say {message}", "none", "", ""))
                        .error()
                        .code())
                .isEqualTo("Automation.UnsafePlaceholder");
    }

    @Test
    void aPlayerDiesRuleNeedsACooldownOfAtLeastOneSecond() {
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "player-dies",
                                        "",
                                        "none",
                                        "",
                                        "message-player",
                                        "died {player}",
                                        "none",
                                        "",
                                        "0"))
                        .error()
                        .code())
                .isEqualTo("Automation.CooldownTooLow");
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "player-dies",
                                        "",
                                        "none",
                                        "",
                                        "message-player",
                                        "died {player}",
                                        "none",
                                        "",
                                        "1"))
                        .isSuccess())
                .isTrue();
    }

    @Test
    void theGlobalSwitchStopsEverything() {
        save(form("Ping", "join", "", "none", "", "message-all", "ping", "none", "", ""));
        run("cc-set", Map.of("id", "controlcore:automation-enabled", "value", "false"));

        platform.connectedPublisher.publish(new PlayerJoined(platform.players.join("Eve")));

        assertThat(platform.messenger.broadcasts).isEmpty();
    }

    @Test
    void aRuleCanBeCreatedTurnedOffAndTheViewListsWhatModsOffer() {
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "note").run(context -> {}));
        ControlCoreApi.get().actions().registerTrigger("arena", "match-won", "An arena match is won");

        Result<String> saved = view().save(
                        Optional.empty(),
                        form("Quiet", "join", "", "none", "", "message-player", "Hi", "none", "", ""),
                        Optional.of(false));

        assertThat(saved.isSuccess()).isTrue();
        assertThat(view().list().stream().filter(entry -> entry.id().equals("quiet")))
                .allSatisfy(entry -> assertThat(entry.enabled()).isFalse());
        assertThat(String.join("\n", view().modOffers())).contains("arena:note").contains("arena:match-won");
    }

    private void save(AutomationView.Form form) {
        Result<String> saved = view().save(Optional.empty(), form);
        assertThat(saved.isSuccess()).as(saved.toString()).isTrue();
    }

    private AutomationView view() {
        run("open-admin-config", Map.of());
        return platform.controlPanel.lastContent.automation().orElseThrow();
    }

    private static AutomationView.Form form(String... values) {
        List<String> v = List.of(values);
        List<AutomationView.Step> steps = new java.util.ArrayList<>();
        for (int i = 5; i + 1 < v.size() - 1; i += 2) {
            steps.add(new AutomationView.Step(v.get(i), v.get(i + 1)));
        }
        return new AutomationView.Form(v.get(0), v.get(1), v.get(2), v.get(3), v.get(4), steps, v.getLast());
    }

    private Result<Reply> run(String command, Map<String, Object> args) {
        return platform.commands.run(command, admin, args);
    }

    private String reply(String command, Map<String, Object> args) {
        var result = run(command, args);
        assertThat(result.isSuccess()).as(command + " " + args + ": " + result).isTrue();
        return result.value().text().orElse("");
    }

    private String value(String id) {
        return ControlCoreApi.get()
                .settings()
                .read(SettingId.of(id), Optional.empty())
                .value()
                .value();
    }

    @Test
    void anActionThatRecursesForeverDoesNotStopTheOtherRules() {
        var actions = ControlCoreApi.get().actions();
        List<String> ran = new ArrayList<>();
        actions.register(AutomationAction.of("arena", "loop").run(context -> {
            throw new StackOverflowError();
        }));
        actions.register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save(form("First", "every-minutes", "10", "none", "", "mod-action", "arena:loop", "none", "", ""));
        save(form("Second", "every-minutes", "10", "none", "", "mod-action", "arena:note", "none", "", ""));

        platform.scheduler.runAll();
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(10));
        platform.scheduler.runAll();

        assertThat(ran).containsExactly("Second");
    }

    @Test
    void aModActionThatThrowsAnErrorOnAnEventStopsNoOtherRule() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi api = ControlCoreApi.get();
        api.actions().register(AutomationAction.of("arena", "broken").run(context -> {
            throw new NoSuchMethodError("old mod");
        }));
        api.actions().register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save(form("Broken", "join", "", "none", "", "mod-action", "arena:broken", "none", "", ""));
        save(form("Fine", "join", "", "none", "", "mod-action", "arena:note", "none", "", ""));

        platform.connectedPublisher.publish(new PlayerJoined(platform.players.join("Bob")));

        assertThat(ran).containsExactly("Fine");
        assertThat(platform.log.lines).anyMatch(line -> line.startsWith("ERROR") && line.contains("NoSuchMethodError"));
        assertThat(reply("cc-rule-test", Map.of("rule", "broken"))).contains("0/1");
    }

    @Test
    void anyFailureOfOneRulesActionStopsNoOtherRuleOnAnEvent() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi api = ControlCoreApi.get();
        api.actions().register(AutomationAction.of("arena", "assert").run(context -> {
            throw new AssertionError("mod assert");
        }));
        api.actions().register(AutomationAction.of("arena", "deep").run(context -> {
            throw new StackOverflowError("mod deep");
        }));
        api.actions().register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save(form("Assert", "join", "", "none", "", "mod-action", "arena:assert", "none", "", ""));
        save(form("Deep", "join", "", "none", "", "mod-action", "arena:deep", "none", "", ""));
        save(form("Talks", "join", "", "none", "", "message-all", "hello", "none", "", ""));
        save(form("Fine", "join", "", "none", "", "mod-action", "arena:note", "none", "", ""));
        platform.messenger.failsBroadcast = true;

        platform.connectedPublisher.publish(new PlayerJoined(platform.players.join("Bob")));

        assertThat(ran).containsExactly("Fine");
        assertThat(platform.log.lines).anyMatch(line -> line.startsWith("ERROR") && line.contains("Talks"));
    }

    @Test
    void anErrorOutsideAModActionStopsNoOtherRuleOnAnEvent() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save(form("Talks", "join", "", "none", "", "message-all", "hello", "none", "", ""));
        save(form("Fine", "join", "", "none", "", "mod-action", "arena:note", "none", "", ""));
        platform.messenger.onBroadcast = () -> {
            throw new AssertionError("broadcast");
        };

        platform.connectedPublisher.publish(new PlayerJoined(platform.players.join("Bob")));

        assertThat(ran).containsExactly("Fine");
        assertThat(platform.log.lines).anyMatch(line -> line.startsWith("ERROR") && line.contains("Talks"));
    }

    @Test
    void outOfMemoryInAnActionIsLoggedAndThrownOn() {
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "full").run(context -> {
                    throw new OutOfMemoryError("mod heap");
                }));
        save(form("Full", "join", "", "none", "", "mod-action", "arena:full", "none", "", ""));
        PlayerInfo bob = platform.players.join("Bob");

        assertThatThrownBy(() -> platform.connectedPublisher.publish(new PlayerJoined(bob)))
                .isInstanceOf(OutOfMemoryError.class);

        assertThat(platform.log.lines).anyMatch(line -> line.contains("OutOfMemoryError"));
    }

    @Test
    void aTimedRuleThatFailsOutsideAModActionDoesNotCostTheOthersTheirTurn() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save(form("Talks", "every-minutes", "10", "none", "", "message-all", "hello", "none", "", ""));
        save(form("Fine", "every-minutes", "10", "none", "", "mod-action", "arena:note", "none", "", ""));
        platform.messenger.failsBroadcast = true;

        platform.scheduler.runAll();
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(10));
        platform.scheduler.runAll();

        assertThat(ran).containsExactly("Fine");
        assertThat(platform.log.lines)
                .anyMatch(line -> line.startsWith("ERROR") && line.contains("Talks"))
                .noneMatch(line -> line.contains("cannot send"));
    }

    @Test
    void theLogOfAFailedModActionDoesNotQuoteItsMessage() {
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "leak").run(context -> {
                    throw new IllegalStateException("bad value s3cr3t");
                }));
        save(form("Leak", "join", "", "none", "", "mod-action", "arena:leak", "none", "", ""));

        platform.connectedPublisher.publish(new PlayerJoined(platform.players.join("Bob")));

        assertThat(platform.log.lines)
                .anyMatch(line -> line.contains("arena:leak") && line.contains("IllegalStateException"))
                .noneMatch(line -> line.contains("s3cr3t"));
    }

    @Test
    void aWaitingModActionHoldsUpNoOtherTimer() throws InterruptedException {
        var release = new java.util.concurrent.CountDownLatch(1);
        var waitedOut = new java.util.concurrent.atomic.AtomicBoolean();
        waitingRule(release, waitedOut);
        platform.scheduler.apartOnThreads = true;
        tickAfterTenMinutes();
        awaitStarted();

        ControlCoreApi.get().server().restart(Duration.ofSeconds(10), "");
        platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(10));
        platform.scheduler.runAll();

        assertThat(platform.control.stops).hasSize(1);
        assertThat(waitedOut).isFalse();
        release.countDown();
        joinApart();
    }

    @Test
    void theWarningAboutAStuckRuleComesOnceAndQuotesNoValue() throws InterruptedException {
        var release = new java.util.concurrent.CountDownLatch(1);
        waitingRule(release, new java.util.concurrent.atomic.AtomicBoolean());
        platform.scheduler.apartOnThreads = true;
        tickAfterTenMinutes();
        awaitStarted();

        for (int i = 0; i < 4; i++) {
            platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(5));
            platform.scheduler.runAll();
        }

        release.countDown();
        joinApart();
        assertThat(platform.log.lines)
                .filteredOn(line -> line.startsWith("WARN") && line.contains("Stuck"))
                .singleElement()
                .asString()
                .contains("mod-action")
                .doesNotContain("s3cr3t");
    }

    @Test
    void ruleTimesThatPassWhileARuleRunsAreMadeUpOnce() {
        List<String> ran = noting();
        save(form("Often", "every-minutes", "10", "none", "", "mod-action", "arena:note", "none", "", ""));
        save(form("Cron", "cron", "* * * * *", "none", "", "mod-action", "arena:note", "none", "", ""));
        // The settings check after the start also runs apart.
        platform.scheduler.runAll();
        ran.clear();
        platform.scheduler.holdApart = true;

        tickAfterTenMinutes();
        for (int i = 0; i < 3; i++) {
            tickAfterTenMinutes();
        }
        assertThat(platform.scheduler.held).hasSize(1);
        runHeld();

        assertThat(ran).containsExactlyInAnyOrder("Often", "Cron");
    }

    @Test
    void rulesAndTheirActionsKeepTheirOrder() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "say").run(context -> ran.add(context.value())));
        save(form(
                "A",
                "every-minutes",
                "10",
                "none",
                "",
                "mod-action",
                "arena:say a1",
                "mod-action",
                "arena:say a2",
                ""));
        save(form(
                "B",
                "every-minutes",
                "10",
                "none",
                "",
                "mod-action",
                "arena:say b1",
                "mod-action",
                "arena:say b2",
                ""));

        tickAfterTenMinutes();

        assertThat(ran).containsExactly("a1", "a2", "b1", "b2");
    }

    @Test
    void aWaitingRuleDoesNotStartOnceAutomationIsOff() {
        List<String> ran = heldRule();

        run("cc-set", Map.of("id", "controlcore:automation-enabled", "value", "false"));
        runHeld();

        assertThat(ran).isEmpty();
    }

    @Test
    void aWaitingRuleDoesNotStartAfterShutdown() {
        // A built-in action: a mod's is gone after shutdown whether or not the rule is dropped.
        save(form("Talk", "every-minutes", "10", "none", "", "message-all", "hello", "none", "", ""));
        platform.scheduler.holdApart = true;
        tickAfterTenMinutes();

        runtime.shutdown();
        runHeld();

        assertThat(platform.messenger.broadcasts).isEmpty();
    }

    @Test
    void aRuleRemovedWhileItWaitsDoesNotStart() {
        List<String> ran = heldRule();

        run("cc-rule-remove", Map.of("rule", "often"));
        runHeld();

        assertThat(ran).isEmpty();
    }

    @Test
    void aTimedBuiltInActionTakesItsTurnWithTheTimers() throws InterruptedException {
        save(form("Talk", "every-minutes", "10", "none", "", "message-all", "hello", "none", "", ""));
        platform.scheduler.holdApart = true;
        tickAfterTenMinutes();

        platform.scheduler.turn.lock();
        Thread worker = Thread.ofVirtual().start(this::runHeld);
        worker.join(Duration.ofMillis(300));
        assertThat(platform.messenger.broadcasts).isEmpty();
        platform.scheduler.turn.unlock();
        worker.join(Duration.ofSeconds(10));

        assertThat(platform.messenger.broadcasts).hasSize(1);
    }

    @Test
    void aWorkerThatCannotBeStartedIsTriedAgainAtTheNextTick() {
        List<String> ran = noting();
        save(form("Often", "every-minutes", "10", "none", "", "mod-action", "arena:note", "none", "", ""));
        // The settings check after the start also runs apart.
        platform.scheduler.runAll();
        InternalError refused = new InternalError("no thread");
        platform.scheduler.apartThrows = refused;

        assertThatThrownBy(this::tickAfterTenMinutes).isSameAs(refused);
        platform.scheduler.runAll();

        assertThat(ran).containsExactly("Often");
    }

    @Test
    void aBuiltInActionWaitingForItsTurnIsNotCalledUnfinished() throws InterruptedException {
        save(form("Talk", "every-minutes", "10", "none", "", "message-all", "hello", "none", "", ""));
        platform.scheduler.holdApart = true;
        tickAfterTenMinutes();

        platform.scheduler.turn.lock();
        Thread worker = Thread.ofVirtual().start(this::runHeld);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!platform.scheduler.turn.hasQueuedThread(worker) && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(20));
        platform.scheduler.runAll();
        platform.scheduler.turn.unlock();
        worker.join(Duration.ofSeconds(10));

        assertThat(platform.messenger.broadcasts).hasSize(1);
        assertThat(platform.log.lines).noneMatch(line -> line.contains("has not finished"));
    }

    @Test
    void anActionThatThrewIsNotCalledUnfinished() {
        save(form("Toast", "every-minutes", "10", "none", "", "toast-all", "hello", "none", "", ""));
        platform.scheduler.holdApart = true;
        tickAfterTenMinutes();
        platform.overlay.toastFails = true;
        platform.log.onError = () -> {
            platform.log.onError = () -> {};
            platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(20));
            platform.scheduler.runAll();
        };

        runHeld();

        assertThat(platform.log.contains("Automation rule Toast failed")).isTrue();
        assertThat(platform.log.lines).noneMatch(line -> line.contains("has not finished"));
    }

    @Test
    void rulesThatFallDueWhileAnotherRunsRunOnceAfterIt() throws InterruptedException {
        var release = new java.util.concurrent.CountDownLatch(1);
        waitingRule(release, new java.util.concurrent.atomic.AtomicBoolean());
        List<String> ran = noting();
        String later = java.time.LocalTime.ofInstant(
                        platform.clock.now.plus(Duration.ofMinutes(15)), java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        save(form("Later", "every-minutes", "15", "none", "", "mod-action", "arena:note", "none", "", ""));
        save(form("Daily", "daily-at", later, "none", "", "mod-action", "arena:note", "none", "", ""));
        platform.scheduler.apartOnThreads = true;
        tickAfterTenMinutes();
        awaitStarted();

        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(6));
        platform.scheduler.runAll();
        platform.scheduler.runAll();
        assertThat(ran).isEmpty();
        release.countDown();
        joinApart();

        assertThat(ran).containsExactlyInAnyOrder("Later", "Daily");
    }

    @Test
    void aRuleDisabledWhileItWaitsDoesNotStart() {
        List<String> ran = heldRule();

        run("cc-rule-toggle", Map.of("rule", "often"));
        runHeld();

        assertThat(ran).isEmpty();
    }

    @Test
    void timedRulesRunAgainAfterAutomationWasOffAndOn() {
        List<String> ran = heldRule();
        run("cc-set", Map.of("id", "controlcore:automation-enabled", "value", "false"));
        runHeld();
        run("cc-set", Map.of("id", "controlcore:automation-enabled", "value", "true"));

        tickAfterTenMinutes();
        runHeld();

        assertThat(ran).containsExactly("Often");
    }

    @Test
    void aFatalErrorInOneTimedRuleDoesNotKeepTheNextFromRunning() {
        OutOfMemoryError full = new OutOfMemoryError("heap");
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "die").run(context -> {
                    throw full;
                }));
        List<String> ran = noting();
        save(form("First", "every-minutes", "10", "none", "", "mod-action", "arena:die", "none", "", ""));
        save(form("Next", "every-minutes", "10", "none", "", "mod-action", "arena:note", "none", "", ""));
        platform.scheduler.holdApart = true;
        tickAfterTenMinutes();

        assertThatThrownBy(this::runHeld).isSameAs(full);
        platform.scheduler.runAll();
        runHeld();

        assertThat(ran).containsExactly("Next");
    }

    private List<String> noting() {
        List<String> ran = new java.util.concurrent.CopyOnWriteArrayList<>();
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        return ran;
    }

    private List<String> heldRule() {
        List<String> ran = noting();
        save(form("Often", "every-minutes", "10", "none", "", "mod-action", "arena:note", "none", "", ""));
        platform.scheduler.holdApart = true;
        tickAfterTenMinutes();
        return ran;
    }

    private final java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);

    private void awaitStarted() throws InterruptedException {
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
    }

    private void waitingRule(
            java.util.concurrent.CountDownLatch release, java.util.concurrent.atomic.AtomicBoolean waitedOut) {
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "wait").run(context -> {
                    started.countDown();
                    try {
                        waitedOut.set(!release.await(5, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                }));
        save(form("Stuck", "every-minutes", "10", "none", "", "mod-action", "arena:wait s3cr3t", "none", "", ""));
    }

    private void tickAfterTenMinutes() {
        platform.scheduler.runAll();
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(10));
        platform.scheduler.runAll();
    }

    private void runHeld() {
        List<Runnable> waiting = List.copyOf(platform.scheduler.held);
        platform.scheduler.held.clear();
        waiting.forEach(Runnable::run);
    }

    private void joinApart() throws InterruptedException {
        for (Thread thread : platform.scheduler.threads) {
            thread.join(Duration.ofSeconds(10));
        }
    }

    @Test
    void aLeaveRuleRunsOnceHoweverOftenTheLeaveIsReported() {
        List<String> ran = noting();
        save(form("Bye", "leave", "", "none", "", "mod-action", "arena:note", "none", "", ""));
        PlayerInfo bob = platform.players.join("Bob");
        platform.connectedPublisher.publish(new PlayerJoined(bob));

        platform.connectedPublisher.publish(new PlayerLeft(bob));
        platform.connectedPublisher.publish(new PlayerLeft(bob));

        assertThat(ran).containsExactly("Bye");
    }

    @Test
    void somebodyWhoNeverJoinedRunsNoLeaveRule() {
        List<String> ran = noting();
        save(form("Bye", "leave", "", "none", "", "mod-action", "arena:note", "none", "", ""));

        platform.connectedPublisher.publish(new PlayerLeft(platform.players.join("Bob")));

        assertThat(ran).isEmpty();
    }

    @Test
    void theWarningComesForABuiltInActionThatHoldsTheTurn() throws InterruptedException {
        var release = new java.util.concurrent.CountDownLatch(1);
        platform.messenger.onBroadcast = () -> {
            started.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        };
        save(form("Talk", "every-minutes", "10", "none", "", "message-all", "s3cr3t", "none", "", ""));
        platform.scheduler.apartOnThreads = true;
        platform.scheduler.runAll();
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(10));
        // Only the watcher: the worker now holds the turn, which the other timers wait for.
        platform.scheduler.runBeside();
        awaitStarted();

        platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(15));
        platform.scheduler.runBeside();
        platform.scheduler.runBeside();

        assertThat(platform.log.lines)
                .filteredOn(line -> line.startsWith("WARN") && line.contains("Talk"))
                .singleElement()
                .asString()
                .contains("message-all")
                .doesNotContain("s3cr3t");
        release.countDown();
        joinApart();
    }

    @Test
    void aWaitingRuleWhoseTriggerIsEditedDoesNotStart() {
        List<String> ran = heldRule();

        assertThat(view().save(
                                Optional.of("often"),
                                form(
                                        "Often",
                                        "every-minutes",
                                        "20",
                                        "none",
                                        "",
                                        "mod-action",
                                        "arena:note",
                                        "none",
                                        "",
                                        ""))
                        .isSuccess())
                .isTrue();
        runHeld();

        assertThat(ran).isEmpty();
    }

    @Test
    void aLeaveRuleRunsOnceForEachStay() {
        List<String> ran = noting();
        save(form("Bye", "leave", "", "none", "", "mod-action", "arena:note", "none", "", ""));
        PlayerInfo bob = platform.players.join("Bob");

        platform.connectedPublisher.publish(new PlayerJoined(bob));
        platform.connectedPublisher.publish(new PlayerLeft(bob));
        platform.connectedPublisher.publish(new PlayerLeft(bob));
        platform.connectedPublisher.publish(new PlayerJoined(bob));
        platform.connectedPublisher.publish(new PlayerLeft(bob));

        assertThat(ran).containsExactly("Bye", "Bye");
    }
}
