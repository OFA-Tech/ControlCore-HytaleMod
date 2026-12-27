package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.AutomationAction;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.application.players.CommandChecks;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.automation.ActionKind;
import net.ofatech.controlcore.domain.model.automation.AutomationView;
import net.ofatech.controlcore.domain.model.automation.Rule;
import net.ofatech.controlcore.domain.model.automation.Trigger;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.model.keys.Key;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.keys.KeySignal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CommandTriggerRuntimeTest extends RuntimeTestBase {

    private PlayerInfo player;

    @BeforeEach
    void startUp() {
        platform.commandPaths.command("home", "h").sub("set", "s");
        platform.commandPaths.command("cc-msg", "whisper");
        platform.automationRules.rules.add(new Rule(
                "private",
                "Private",
                true,
                Trigger.COMMAND_RUN,
                "cc-msg",
                List.of(),
                List.of(new Rule.Action(ActionKind.MESSAGE_ALL, "private command fired")),
                0,
                0));
        runtime.setup();
        runtime.start();
        player = platform.players.join("Ana");
    }

    @Test
    void parentRuleSeesCanonicalPathAndNeverTheArguments() {
        save("Home", "home", broadcast("{command}"));
        int reads = platform.automationRules.reads;
        type("h s session-password --text=private-text");
        assertThat(platform.automationRules.reads).isEqualTo(reads);
        assertThat(platform.messenger.broadcasts).isEmpty();
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).containsExactly("home set");
        assertThat(platform.log.lines)
                .noneMatch(line -> line.contains("session-password") || line.contains("private-text"));
        assertThat(platform.changeLog.records)
                .noneMatch(record -> record.toString().contains("session-password")
                        || record.toString().contains("private-text"));
    }

    @Test
    void aliasRuleMatchesTheCanonicalPath() {
        save("Home", "h s", broadcast("{command}"));
        type("home set");
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).containsExactly("home set");
    }

    @Test
    void disabledDeletedAndEditedRulesAreRechecked() {
        save("Off", "home", broadcast("off"));
        save("Gone", "home", broadcast("gone"));
        save("Edited", "home", broadcast("before"));
        type("home");
        assertThat(view().toggle("off").isSuccess()).isTrue();
        assertThat(view().remove("gone").isSuccess()).isTrue();
        assertThat(view().save(Optional.of("edited"), form("Edited", "home", "5", broadcast("after")))
                        .isSuccess())
                .isTrue();
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).containsExactly("after");
    }

    @Test
    void aDepartedPlayerKeepsTheirCooldownAndOnlyPlayerActionsAreSkipped() {
        save("Home", "home", new AutomationView.Step("message-player", "for you"), broadcast("{player}: {command}"));
        type("home");
        type("home set");
        platform.players.leave(player);
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).containsExactly("Ana: home");
        assertThat(platform.messenger.textsTo(player.id())).isEmpty();
        assertThat(platform.log.lines).noneMatch(line -> line.contains("NoPlayer"));
    }

    @Test
    void cooldownClaimedOnlineStillAppliesToAnAlreadyQueuedCommandAfterLeaving() {
        save("Home", "home", broadcast("{command}"));
        platform.scheduler.holdApart = true;
        type("home");
        platform.scheduler.runAll();
        type("home set");
        platform.scheduler.holdApart = false;
        List.copyOf(platform.scheduler.held).forEach(Runnable::run);
        assertThat(platform.messenger.broadcasts).containsExactly("home");
        platform.players.leave(player);
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).containsExactly("home");
    }

    @Test
    void commandPlayerAndServerActionsDoNotFireCommandRules() {
        save("Continue", "home set", broadcast("should not run"));
        save(
                "Start",
                "home",
                new AutomationView.Step("command-player", "home set"),
                new AutomationView.Step("command-server", "home set"));
        type("home");
        platform.scheduler.runAll();
        platform.scheduler.runAll();
        assertThat(platform.commandRunner.runs)
                .extracting(run -> run.command())
                .containsExactly("home set", "home set");
        assertThat(platform.messenger.broadcasts).isEmpty();
    }

    @Test
    void aModActionCallingTheControlCoreCommandCheckDoesNotFireAnotherRule() {
        ControlCoreApi.get()
                .actions()
                .register(AutomationAction.of("example", "shortcut")
                        .run(context -> service(CommandChecks.class).mayRunFromControl(player.id(), "home set")));
        save("Start", "home", new AutomationView.Step("mod-action", "example:shortcut"));
        save("Continue", "home set", broadcast("should not run"));
        type("home");
        platform.scheduler.runAll();
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).isEmpty();
    }

    @Test
    void keyAndShortcutRunsAreObservedOnceEach() {
        save("Home", "home", broadcast("{command}"));
        ControlCoreApi.get()
                .keymaps()
                .register(KeyAction.of("test", "home").command("home").defaultKeys(Key.R));
        platform.input.press(player.id(), KeySignal.ABILITY_3);
        platform.scheduler.runAll();
        platform.clock.now = platform.clock.now.plusSeconds(5);
        assertThat(ControlCoreApi.get()
                        .hub()
                        .shortcuts()
                        .add(Shortcut.of("Home", "home set"))
                        .isSuccess())
                .isTrue();
        assertThat(ControlCoreApi.get()
                        .hub()
                        .shortcuts()
                        .run(player.id(), "Home")
                        .isSuccess())
                .isTrue();
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).containsExactly("home", "home set");
    }

    @Test
    void commandRuleHasAMinimumCooldownAndRejectsPrivateAliases() {
        assertThat(view().save(Optional.empty(), form("Zero", "home", "0", broadcast("no")))
                        .error()
                        .code())
                .isEqualTo("Automation.CooldownTooLow");
        assertThat(view().save(Optional.empty(), form("Private", "whisper", "5", broadcast("no")))
                        .error()
                        .code())
                .isEqualTo("Automation.PrivateCommand");
    }

    @Test
    void testCommandUsesAFakePathWithoutRunningItAndRefusesTrailingArguments() {
        save("Home", "home", broadcast("{command}"));
        assertThat(platform.commands
                        .run("cc-rule-test", player, Map.of("rule", "home", "command", "h s"))
                        .isSuccess())
                .isTrue();
        assertThat(platform.messenger.broadcasts).containsExactly("home set");
        assertThat(platform.commandRunner.runs).isEmpty();
        var result = platform.commands.run("cc-rule-test", player, Map.of("rule", "home", "command", "h private-text"));
        assertThat(result.error().code()).isEqualTo("Automation.InvalidTriggerValue");
        assertThat(result.error().toString()).doesNotContain("private-text");
    }

    @Test
    void privateRegistrationAppliesToQueuedRulesUntilTheModStops() {
        save("Home", "home", broadcast("{command}"));
        type("h s");
        platform.mods.loaded.add("example");
        ControlCoreApi.get().actions().keepPrivate("example", "h s");
        platform.scheduler.runAll();
        type("home set");
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).isEmpty();
        platform.mods.stop("example");
        type("home set");
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).containsExactly("home set");
    }

    @Test
    void handEditedRuleOnBuiltInPrivateCommandNeverRuns() {
        type("whisper a private message");
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).isEmpty();
    }

    @Test
    void commandGateStopsTheRuleAlongWithTheCommand() {
        save("Home", "home", broadcast("{command}"));
        PlayerInfo stopped = platform.players.join("Stopped");
        platform.deniedNodesFor.put(stopped.id(), List.of("settings", "admin"));
        ControlCoreApi.get()
                .playerActs()
                .guard(
                        "test:stop",
                        (who, act) -> !who.equals(stopped.id()) || act != PlayerAct.COMMAND,
                        java.util.Set.of());
        assertThat(platform.commandGate.types(stopped.id(), "/home")).isFalse();
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).isEmpty();
    }

    @Test
    void unknownPermissionDeniedAndCancelledInputsFireNothing() {
        save("Home", "home", broadcast("{command}"));
        type("something-unknown home");
        platform.commandGate.cancelNext = true;
        type("home");
        platform.commandGate.denied = true;
        type("home set");
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).isEmpty();
        platform.commandGate.denied = false;
        type("home");
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).containsExactly("home");
    }

    @Test
    void disabledRulesStillCountTowardsTheLimit() {
        for (int i = 0; i < 19; i++) {
            save("Rule " + i, "home", broadcast("no"));
            assertThat(view().toggle("rule-" + i).isSuccess()).isTrue();
        }
        assertThat(view().save(Optional.empty(), form("Extra", "home", "5", broadcast("no")))
                        .error()
                        .code())
                .isEqualTo("Automation.TooManyForTrigger");
    }

    @Test
    void busyWorkerLeavesTheQueueBoundedAndWarnsAtMostOncePerMinute() {
        save("Home", "home", broadcast("{player}"));
        platform.scheduler.holdApart = true;
        type("home");
        platform.scheduler.runAll();
        for (int i = 0; i < 110; i++) {
            PlayerInfo sender = platform.players.join("Sender" + i);
            platform.commandGate.types(sender.id(), "/home");
            platform.scheduler.runAll();
        }
        assertThat(platform.messenger.broadcasts).isEmpty();
        platform.scheduler.holdApart = false;
        List.copyOf(platform.scheduler.held).forEach(Runnable::run);
        platform.scheduler.runAll();
        assertThat(platform.messenger.broadcasts).startsWith("Ana", "Sender10").doesNotContain("Sender9");
        assertThat(platform.log.lines)
                .filteredOn(line -> line.contains("command queue is full"))
                .hasSize(1);
        assertThat(view().list()).filteredOn(rule -> rule.name().equals("Home")).allMatch(rule -> !rule.enabled());
        assertThat(platform.changeLog.records)
                .anyMatch(record ->
                        record.kind() == net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind.AUTOMATION
                                && record.target().equals("home")
                                && record.newValue().contains("loop breaker"));
    }

    private void type(String line) {
        assertThat(platform.commandGate.types(player.id(), "/" + line)).isTrue();
    }

    private void save(String name, String path, AutomationView.Step... steps) {
        assertThat(view().save(Optional.empty(), form(name, path, "5", steps)).isSuccess())
                .as(name)
                .isTrue();
    }

    private AutomationView view() {
        assertThat(platform.commands.run("open-admin-config", player, Map.of()).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.automation().orElseThrow();
    }

    private static AutomationView.Step broadcast(String text) {
        return new AutomationView.Step("message-all", text);
    }

    private static AutomationView.Form form(String name, String path, String cooldown, AutomationView.Step... steps) {
        return new AutomationView.Form(name, "command-run", path, "none", "", List.of(steps), cooldown);
    }
}
