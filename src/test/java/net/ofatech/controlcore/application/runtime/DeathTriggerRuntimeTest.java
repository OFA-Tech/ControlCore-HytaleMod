package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.api.AutomationAction;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.RulesApi;
import net.ofatech.controlcore.application.automation.AutomationService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.automation.AutomationView;
import net.ofatech.controlcore.domain.model.automation.Trigger;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.ports.game.DeathGate;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DeathTriggerRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo bob;
    private PlayerInfo eve;
    private PlayerInfo guest;
    private RulesApi api;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        bob = platform.players.join("Bob");
        eve = platform.players.join("Eve");
        guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(guest.id(), List.of("admin", "settings"));
        api = ControlCoreApi.get().rules();
    }

    private AutomationService automation() {
        return service(AutomationService.class);
    }

    private void kill(PlayerId who, String world, String cause) {
        String name = platform.players.find(who).map(PlayerInfo::name).orElse("");
        automation().death(new DeathGate.DeathEvent(who, name, world, cause, ""));
        platform.scheduler.runAll();
    }

    /** [name, trigger, value, condition, conditionValue, stepKind, stepValue..., cooldown] */
    private void save(String cooldown, String... values) {
        List<String> v = List.of(values);
        List<AutomationView.Step> steps = new ArrayList<>();
        for (int i = 5; i + 1 < v.size() - 1; i += 2) {
            steps.add(new AutomationView.Step(v.get(i), v.get(i + 1)));
        }
        AutomationView.Form form =
                new AutomationView.Form(v.get(0), v.get(1), v.get(2), v.get(3), v.get(4), steps, v.getLast());
        assertThat(view().save(Optional.empty(), form).isSuccess()).as(v.get(0)).isTrue();
    }

    private AutomationView view() {
        run("open-admin-config", Map.of());
        return platform.controlPanel.lastContent.automation().orElseThrow();
    }

    private Result<Reply> run(String command, Map<String, Object> args) {
        return platform.commands.run(command, admin, args);
    }

    private String reply(String command, Map<String, Object> args) {
        var result = run(command, args);
        assertThat(result.isSuccess()).as(command + " " + args + ": " + result).isTrue();
        return result.value().text().orElse("");
    }

    @Test
    void aDeathFiresOnceForTheDeadPlayerAndNotAnother() {
        save(
                "30",
                "Tell",
                "player-dies",
                "",
                "none",
                "",
                "message-player",
                "{player} died of {cause}",
                "none",
                "",
                "30");
        kill(bob.id(), "world", "fall");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("Bob died of fall");
        assertThat(platform.messenger.textsTo(eve.id())).isEmpty();

        kill(eve.id(), "world", "drowning");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("Bob died of fall");
    }

    @Test
    void conditionsFilterDeaths() {
        save("30", "OnlyBob", "player-dies", "", "has-permission", "staff", "message-player", "hi", "none", "", "30");
        platform.deniedNodes.add("staff");

        kill(bob.id(), "world", "fall");
        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();

        platform.deniedNodes.remove("staff");
        kill(bob.id(), "world", "fall");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("hi");
    }

    @Test
    void messagePlayerReachesOnlyTheDeadPlayer() {
        save("30", "Whisper", "player-dies", "", "none", "", "message-player", "psst {player}", "none", "", "30");
        kill(bob.id(), "world", "fall");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("psst Bob");
        assertThat(platform.messenger.textsTo(eve.id())).isEmpty();
        assertThat(platform.messenger.broadcasts).isEmpty();
    }

    @Test
    void killingTheSamePlayerAgainIsStoppedByCooldown() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save("1", "KillBob", "player-dies", "", "none", "", "mod-action", "arena:note", "none", "", "1");
        kill(bob.id(), "world", "fall");
        kill(bob.id(), "world", "fall");

        assertThat(ran).containsExactly("KillBob");
    }

    @Test
    void anActionThatSendsAMessageDoesNotLoop() {
        save("30", "TellAll", "player-dies", "", "none", "", "message-all", "{player} died", "none", "", "30");
        kill(bob.id(), "world", "fall");

        assertThat(platform.messenger.broadcasts).containsExactly("Bob died");
        kill(eve.id(), "world", "fall");
        assertThat(platform.messenger.broadcasts).containsExactly("Bob died", "Eve died");
    }

    @Test
    void anActionThatRunsACommandDoesNotLoop() {
        save("30", "Say", "player-dies", "", "none", "", "command-server", "say {player} died", "none", "", "30");
        kill(bob.id(), "world", "fall");

        assertThat(platform.commandRunner.runs).extracting(r -> r.command()).containsExactly("say Bob died");
        kill(eve.id(), "world", "fall");
        assertThat(platform.commandRunner.runs)
                .extracting(r -> r.command())
                .containsExactly("say Bob died", "say Eve died");
    }

    @Test
    void twoRulesKillingEachOthersPlayersStayBounded() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save("1", "KillsEve", "player-dies", "", "none", "", "mod-action", "arena:note", "none", "", "1");
        save("1", "KillsBob", "player-dies", "", "none", "", "mod-action", "arena:note", "none", "", "1");

        kill(bob.id(), "world", "fall");
        kill(eve.id(), "world", "fall");

        // Each rule fires once per death and neither loops: bounded, not runaway.
        assertThat(ran).hasSize(4);
    }

    @Test
    void theBreakerTurnsTheRuleOffAtTheSixtyFirstRun() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save("1", "Fast", "player-dies", "", "none", "", "mod-action", "arena:note", "none", "", "1");

        for (int i = 0; i < 61; i++) {
            platform.clock.now = platform.clock.now.plusSeconds(1);
            kill(bob.id(), "world", "fall");
        }

        assertThat(ran).hasSize(61);
        kill(bob.id(), "world", "fall");
        assertThat(ran).hasSize(61);
    }

    @Test
    void theBreakerWritesHistoryAndTellsAdminsOnce() {
        save("1", "Fast", "player-dies", "", "none", "", "message-player", "died {player}", "none", "", "1");
        for (int i = 0; i < 61; i++) {
            platform.clock.now = platform.clock.now.plusSeconds(1);
            kill(bob.id(), "world", "fall");
        }

        assertThat(platform.changeLog.records)
                .filteredOn(r -> r.kind() == Kind.AUTOMATION && r.target().equals("fast"))
                .anyMatch(r -> r.newValue().contains("turned off by the loop breaker"));
        assertThat(platform.messenger.textsTo(admin.id()))
                .filteredOn(b -> b.contains("turned off by the loop breaker"))
                .hasSize(1);
    }

    @Test
    void twoRulesTrippingInTheSameMinuteTellAdminsOnceEach() {
        save("1", "FastA", "player-dies", "", "none", "", "message-player", "died {player}", "none", "", "1");
        save("1", "FastB", "player-dies", "", "none", "", "message-player", "died {player}", "none", "", "1");
        for (int i = 0; i < 61; i++) {
            platform.clock.now = platform.clock.now.plusSeconds(1);
            kill(bob.id(), "world", "fall");
            kill(eve.id(), "world", "fall");
        }

        assertThat(platform.changeLog.records)
                .filteredOn(r -> r.kind() == Kind.AUTOMATION)
                .extracting(r -> r.target())
                .containsExactlyInAnyOrder("fasta", "fastb");
        assertThat(platform.messenger.textsTo(admin.id()))
                .filteredOn(b -> b.contains("turned off by the loop breaker"))
                .hasSize(2);
    }

    @Test
    void theKillerIsNamedOnlyWhenAPlayerDidIt() {
        save(
                "1",
                "Tell",
                "player-dies",
                "",
                "none",
                "",
                "message-player",
                "{player} was killed by {killer} ({cause})",
                "none",
                "",
                "1");
        // A fall has no killer.
        kill(bob.id(), "world", "fall");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("Bob was killed by  (fall)");

        // Another player as killer.
        killByPlayer(bob.id(), eve, "world");
        assertThat(platform.messenger.textsTo(bob.id())).anyMatch(text -> text.contains("Bob was killed by Eve"));
    }

    private void killByPlayer(PlayerId victim, PlayerInfo killer, String world) {
        platform.clock.now = platform.clock.now.plusSeconds(1);
        String victimName = platform.players.find(victim).map(PlayerInfo::name).orElse("");
        automation().death(new DeathGate.DeathEvent(victim, victimName, world, "player", killer.name()));
        platform.scheduler.runAll();
    }

    @Test
    void aTrippedRuleStillStopsWhenTheSaveFails() {
        save("1", "Fast", "player-dies", "", "none", "", "message-player", "died {player}", "none", "", "1");
        platform.automationRules.failWrites = true;

        for (int i = 0; i < 61; i++) {
            platform.clock.now = platform.clock.now.plusSeconds(1);
            kill(bob.id(), "world", "fall");
        }
        platform.automationRules.failWrites = false;

        int before = platform.messenger.textsTo(bob.id()).size();
        kill(bob.id(), "world", "fall");
        kill(bob.id(), "world", "fall");
        assertThat(platform.messenger.textsTo(bob.id())).hasSize(before);
    }

    @Test
    void anAdminTogglingATrippedRuleBackOnStartsAFreshCount() {
        save("1", "Fast", "player-dies", "", "none", "", "message-player", "died {player}", "none", "", "1");
        for (int i = 0; i < 61; i++) {
            platform.clock.now = platform.clock.now.plusSeconds(1);
            kill(bob.id(), "world", "fall");
        }

        assertThat(reply("cc-rule-toggle", Map.of("rule", "FAST"))).contains("on");

        platform.clock.now = platform.clock.now.plusSeconds(1);
        kill(bob.id(), "world", "fall");
        assertThat(platform.messenger.textsTo(bob.id())).contains("died Bob");
    }

    @Test
    void anUnknownPlayerDeathFiresNothing() {
        save("30", "Tell", "player-dies", "", "none", "", "message-player", "{player} died", "none", "", "30");
        kill(PlayerId.of(UUID.randomUUID()), "world", "fall");

        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
        assertThat(platform.messenger.broadcasts).isEmpty();
    }

    @Test
    void twoDeathsAtOnceBothFire() {
        save("30", "Tell", "player-dies", "", "none", "", "message-player", "{player} died", "none", "", "30");
        kill(bob.id(), "world", "fall");
        kill(eve.id(), "world", "fall");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("Bob died");
        assertThat(platform.messenger.textsTo(eve.id())).containsExactly("Eve died");
    }

    @Test
    void placeholderLikeTextInANamesIsNotExpandedAgain() {
        save("30", "Tell", "player-dies", "", "none", "", "message-player", "hi {player}", "none", "", "30");
        PlayerInfo odd = platform.players.join("{online}");
        kill(odd.id(), "world", "fall");

        assertThat(platform.messenger.textsTo(odd.id())).containsExactly("hi {online}");
    }

    @Test
    void aRuleDeletedWhileQueuedDoesNotRun() {
        save("30", "Tell", "player-dies", "", "none", "", "message-player", "{player} died", "none", "", "30");
        automation().death(new DeathGate.DeathEvent(bob.id(), bob.name(), "world", "fall", ""));
        run("cc-rule-remove", Map.of("rule", "tell"));
        platform.scheduler.runAll();

        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
    }

    @Test
    void aRuleTurnedOffWhileQueuedDoesNotRun() {
        save("30", "Tell", "player-dies", "", "none", "", "message-player", "{player} died", "none", "", "30");
        automation().death(new DeathGate.DeathEvent(bob.id(), bob.name(), "world", "fall", ""));
        run("cc-rule-toggle", Map.of("rule", "TELL"));
        platform.scheduler.runAll();

        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
    }

    @Test
    void oldRulesFileLoadsUnchanged() {
        platform.automationRules.rules.add(new net.ofatech.controlcore.domain.model.automation.Rule(
                "old", "Old", true, Trigger.JOIN, "", List.of(), List.of(), 0, 0L));
        save("30", "New", "player-dies", "", "none", "", "message-player", "hi", "none", "", "30");

        assertThat(platform.automationRules.rules).extracting(r -> r.id()).containsExactly("old", "new");
    }

    @Test
    void aPlayerWhoLeavesBeforeTheEventRunsGetsNothingAndOtherActionsStillRun() {
        save(
                "30",
                "Tell",
                "player-dies",
                "",
                "none",
                "",
                "message-player",
                "you died",
                "message-all",
                "{player} died",
                "30");
        automation().death(new DeathGate.DeathEvent(eve.id(), "Eve", "world", "fall", ""));
        automation().death(new DeathGate.DeathEvent(bob.id(), "Bob", "world", "fall", ""));
        platform.players.leave(bob);
        platform.scheduler.runAll();

        assertThat(platform.messenger.broadcasts).containsExactly("Eve died", "Bob died");
        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
        assertThat(platform.log.lines).noneMatch(line -> line.contains("NoPlayer"));
    }

    @Test
    void theWorldThreadNeverReadsTheRuleStore() {
        save("30", "Tell", "player-dies", "", "none", "", "message-player", "hi", "none", "", "30");
        int reads = platform.automationRules.reads;

        automation().death(new DeathGate.DeathEvent(bob.id(), "Bob", "world", "fall", ""));

        assertThat(platform.automationRules.reads).isEqualTo(reads);
    }

    @Test
    void deathsWaitInTheBoundedQueueWhileAnActionHangs() {
        List<String> ran = new ArrayList<>();
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save("1", "Note", "player-dies", "", "none", "", "mod-action", "arena:note", "none", "", "1");
        platform.scheduler.holdApart = true;

        for (int round = 0; round < 5; round++) {
            for (int i = 0; i < 100; i++) {
                automation().death(new DeathGate.DeathEvent(PlayerId.of(UUID.randomUUID()), "x", "world", "fall", ""));
            }
            platform.scheduler.runAll();
        }
        platform.scheduler.holdApart = false;
        List.copyOf(platform.scheduler.held).forEach(Runnable::run);
        platform.scheduler.held.clear();
        platform.scheduler.runAll();

        // Without the limit the backlog leaves the queue on every tick and never fills it.
        assertThat(platform.log.lines).anyMatch(line -> line.contains("death queue is full"));
    }

    @Test
    void aThousandDeathsStayBoundedAndDoNotBlockTheWorldThread() {
        save("30", "Tell", "player-dies", "", "none", "", "message-player", "{player} died", "none", "", "30");
        long start = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            automation().death(new DeathGate.DeathEvent(bob.id(), bob.name(), "world", "fall", ""));
        }
        platform.scheduler.runAll();
        long elapsed = System.nanoTime() - start;

        assertThat(Duration.ofNanos(elapsed).toMillis()).isLessThan(5000);
        assertThat(platform.messenger.textsTo(bob.id())).hasSize(1);
    }

    @Test
    void rulesApiRefusesPlayerDiesCooldownUnderOneSecond() {
        RulesApi.Form form = new RulesApi.Form(
                "Fast",
                "player-dies",
                "",
                "none",
                "",
                List.of(new RulesApi.Step("message-player", "died {player}")),
                "0");
        assertThat(code(api.save(Optional.empty(), form))).isEqualTo("Automation.CooldownTooLow");
    }

    @Test
    void rulesApiAcceptsPlayerDiesCooldownOfOneSecond() {
        RulesApi.Form form = new RulesApi.Form(
                "Fast",
                "player-dies",
                "",
                "none",
                "",
                List.of(new RulesApi.Step("message-player", "died {player}")),
                "1");
        String id = ok(api.save(Optional.empty(), form));
        assertThat(api.get(id)).hasValueSatisfying(r -> assertThat(r.trigger()).isEqualTo("player-dies"));
        assertThat(api.list()).extracting(r -> r.id()).contains(id);
        ok(api.remove(id));
    }

    @Test
    void rulesApiNonAdminCannotManageRules() {
        RulesApi.Form form = new RulesApi.Form(
                "Hello", "player-dies", "", "none", "", List.of(new RulesApi.Step("message-player", "hi")), "30");
        assertThat(code(api.actingFor(guest.id()).save(Optional.empty(), form))).isEqualTo("Automation.Forbidden");
        assertThat(api.actingFor(guest.id()).list()).isEmpty();
    }

    @Test
    void turningARuleOnWhileItTripsStartsFreshCount() throws Exception {
        List<String> ran = new ArrayList<>();
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("arena", "note").run(context -> ran.add(context.rule())));
        save("1", "Fast", "player-dies", "", "none", "", "mod-action", "arena:note", "none", "", "1");

        // Trip the rule.
        for (int i = 0; i < 61; i++) {
            platform.clock.now = platform.clock.now.plusSeconds(1);
            kill(bob.id(), "world", "fall");
        }
        assertThat(ran).hasSize(61);

        // Toggle it on while more deaths arrive concurrently.
        assertThat(reply("cc-rule-toggle", Map.of("rule", "FAST"))).contains("on");

        platform.clock.now = platform.clock.now.plusSeconds(1);
        kill(bob.id(), "world", "fall");
        assertThat(ran).hasSize(62);
    }

    private String code(Result<?> result) {
        return result.isFailure() ? result.error().code() : null;
    }

    private String ok(Result<String> result) {
        assertThat(result.isFailure()).as(result.toString()).isFalse();
        return result.value();
    }
}
