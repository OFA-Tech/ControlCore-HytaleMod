package net.ofatech.controlcore.application.keymaps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.keys.CustomKeyBind;
import net.ofatech.controlcore.domain.model.keys.GameAction;
import net.ofatech.controlcore.domain.model.keys.GameActionMode;
import net.ofatech.controlcore.domain.model.keys.Key;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.keys.KeySignal;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.ports.game.CommandRunner;
import net.ofatech.controlcore.fakes.FakeClock;
import net.ofatech.controlcore.fakes.FakeCustomKeyBindStore;
import net.ofatech.controlcore.fakes.FakeKeyBindStore;
import net.ofatech.controlcore.fakes.FakeKeyGameActionStore;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.FakePlayerInput;
import net.ofatech.controlcore.fakes.FakePlayers;
import net.ofatech.controlcore.fakes.RecordingCommandRunner;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.fakes.TestTexts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class KeyDispatcherTest {

    private final FakePlayers players = new FakePlayers();
    private final FakeClock clock = new FakeClock();
    private final FakeKeyBindStore serverBinds = new FakeKeyBindStore();
    private final RecordingCommandRunner runner = new RecordingCommandRunner();
    private final FakePlayerInput input = new FakePlayerInput();
    private final FakeCustomKeyBindStore customBinds = new FakeCustomKeyBindStore();
    private final FakeKeyGameActionStore gameActions = new FakeKeyGameActionStore();
    private final Set<String> denied = new HashSet<>();
    private final KeymapRegistry keymaps = new KeymapRegistry(
            serverBinds,
            customBinds,
            gameActions,
            new FakePlayerData(),
            (player, node) -> !denied.contains(node),
            new RecordingLog(),
            ChangeRecorder.NONE);
    private PlayerId caio;
    private final KeyDispatcher dispatcher =
            new KeyDispatcher(keymaps, runner, players, (who, command) -> true, clock, new RecordingLog());

    @BeforeEach
    void setUp() {
        PlayerInfo info = players.join("Caio");
        caio = info.id();
        input.listen(dispatcher);
        keymaps.register(KeyAction.of("homes", "home").command("home {player}").defaultKeys(Key.F));
        keymaps.register(KeyAction.of("homes", "spawn").command("/spawn").defaultKeys(Key.CTRL, Key.F));
    }

    @Test
    void aPressRunsTheCommandAsThePlayerAndCancelsTheGameAction() {
        boolean cancelled = input.press(caio, KeySignal.USE);

        assertThat(cancelled).isTrue();
        assertThat(commands()).containsExactly("home Caio");
    }

    @Test
    void anActionChoosesHowSoonItsKeysCanFireAgain() {
        keymaps.register(KeyAction.of("combo", "strike")
                .command("strike")
                .defaultKeys(Key.R)
                .repeatCooldown(Duration.ofMillis(50)));

        input.press(caio, KeySignal.ABILITY_3);
        clock.now = clock.now.plus(Duration.ofMillis(40));
        input.press(caio, KeySignal.ABILITY_3);
        clock.now = clock.now.plus(Duration.ofMillis(60));
        input.press(caio, KeySignal.ABILITY_3);
        input.press(caio, KeySignal.USE);
        clock.now = clock.now.plus(Duration.ofMillis(100));
        input.press(caio, KeySignal.USE);

        assertThat(commands()).containsExactly("strike", "strike", "home Caio");
    }

    @Test
    void theGameActionCanBeKeptForEveryBind() {
        dispatcher.keepGameActions(true);

        boolean cancelled = input.press(caio, KeySignal.USE);

        assertThat(cancelled).isFalse();
        assertThat(commands()).containsExactly("home Caio");
    }

    @Test
    void aBindsOwnChoiceWinsOverTheServerSetting() {
        SettingId home = SettingId.of("homes:home");

        keymaps.setGameAction(home, GameActionMode.KEEP);
        assertThat(input.press(caio, KeySignal.USE)).isFalse();

        clock.now = clock.now.plus(Duration.ofSeconds(1));
        dispatcher.keepGameActions(true);
        keymaps.setGameAction(home, GameActionMode.REPLACE);
        assertThat(input.press(caio, KeySignal.USE)).isTrue();

        clock.now = clock.now.plus(Duration.ofSeconds(1));
        keymaps.setGameAction(home, GameActionMode.SERVER_SETTING);
        assertThat(input.press(caio, KeySignal.USE)).isFalse();
        assertThat(gameActions.values).isEmpty();
    }

    @Test
    void theCombinationWithMoreHeldKeysWins() {
        input.hold(caio, KeySignal.CROUCHING);

        input.press(caio, KeySignal.USE);

        assertThat(commands()).containsExactly("spawn");
    }

    @Test
    void pressesWithoutABindingKeepTheirGameAction() {
        assertThat(input.press(caio, KeySignal.ABILITY_1)).isFalse();
        assertThat(commands()).isEmpty();
    }

    @Test
    void repeatsWithinTheCooldownRunOnce() {
        input.press(caio, KeySignal.USE);
        input.press(caio, KeySignal.USE);
        clock.now = clock.now.plus(Duration.ofSeconds(1));
        input.press(caio, KeySignal.USE);

        assertThat(commands()).containsExactly("home Caio", "home Caio");
    }

    @Test
    void playersRebindTheirOwnKeys() {
        keymaps.bind(SettingId.of("homes:home"), caio, "alt+3");

        input.press(caio, KeySignal.USE);
        input.hold(caio, KeySignal.WALKING);
        boolean cancelled = input.press(caio, KeySignal.HOTBAR_3);

        assertThat(commands()).containsExactly("home Caio");
        assertThat(cancelled).as("hotbar changes are never cancelled").isFalse();
    }

    @Test
    void combinationsOfHeldStatesFireWhenTheyAllGoDown() {
        List<PlayerId> pressed = new ArrayList<>();
        keymaps.register(
                KeyAction.of("moves", "slide").onPress(pressed::add).defaultKeys(GameAction.SPRINT, GameAction.CROUCH));

        input.hold(caio, KeySignal.SPRINTING);
        input.hold(caio, KeySignal.SPRINTING, KeySignal.CROUCHING);
        input.hold(caio, KeySignal.SPRINTING, KeySignal.CROUCHING, KeySignal.MOVING);

        assertThat(pressed).containsExactly(caio);
    }

    @Test
    void undetectableBindingsAreKeptButNeverFire() {
        keymaps.bind(SettingId.of("homes:home"), caio, "h");

        assertThat(input.press(caio, KeySignal.USE)).isFalse();
        assertThat(keymaps.keysFor(SettingId.of("homes:home"), caio)).hasToString("H");
        assertThat(KeymapsText.problems(TestTexts.english(), keymaps.keysFor(SettingId.of("homes:home"), caio)))
                .contains("not available");
    }

    @Test
    void altWithRWarnsThatTheGameMayKeepIt() {
        SettingId home = SettingId.of("homes:home");
        for (String keys : List.of("alt+r", "walk+ability_3", "q | alt+r")) {
            keymaps.bind(home, caio, keys);
            assertThat(KeymapsText.problems(TestTexts.english(), keymaps.keysFor(home, caio)))
                    .as(keys)
                    .contains("may not reach the server");
        }
        for (String keys : List.of("r", "ctrl+r", "alt+ability_4")) {
            keymaps.bind(home, caio, keys);
            assertThat(KeymapsText.problems(TestTexts.english(), keymaps.keysFor(home, caio)))
                    .as(keys)
                    .isEmpty();
        }
    }

    @Test
    void serverBindingsApplyToPlayersWithoutTheirOwn() {
        keymaps.bindServer(SettingId.of("homes:home"), "mouse_middle");

        input.press(caio, KeySignal.USE);
        input.press(caio, KeySignal.PICK);

        assertThat(commands()).containsExactly("home Caio");
        assertThat(serverBinds.values).containsEntry(SettingId.of("homes:home"), "MOUSE_MIDDLE");
    }

    @Test
    void actionsNeedSomethingToRun() {
        assertThat(keymaps.register(KeyAction.of("homes", "nothing")).error().code())
                .isEqualTo("Keys.NothingToRun");
    }

    @Test
    void serverRunActionsNeedTheirPermission() {
        keymaps.register(KeyAction.of("admin", "announce")
                .command("say hi from {player}")
                .runAsServer()
                .defaultKeys(Key.R));
        keymaps.register(KeyAction.of("admin", "heal")
                .command("heal")
                .permission("admin.heal")
                .defaultKeys(Key.Q));

        denied.add(KeymapRegistry.SERVER_KEYS_NODE);
        denied.add("admin.heal");
        boolean cancelled = input.press(caio, KeySignal.ABILITY_3);
        input.press(caio, KeySignal.ABILITY_1);
        denied.clear();
        input.press(caio, KeySignal.ABILITY_3);

        assertThat(cancelled)
                .as("a forbidden action keeps the key's game action")
                .isFalse();
        assertThat(runner.runs).containsExactly(new RecordingCommandRunner.Run(null, "say hi from Caio"));
        denied.add("admin.heal");
        assertThat(keymaps.actionsFor(caio))
                .extracting(action -> action.id().toString())
                .doesNotContain("admin:heal");
        assertThat(keymaps.bind(SettingId.of("admin:heal"), caio, "f").isFailure())
                .isTrue();
    }

    @Test
    void adminsCreateAndRemoveTheirOwnBinds() {
        var added = keymaps.addCustom("Warp-Spawn", "ctrl+r", "/warp spawn {player}", false);
        keymaps.addCustom("announce", "alt", "say restart soon", true);
        input.hold(caio, KeySignal.CROUCHING);
        input.press(caio, KeySignal.ABILITY_3);

        assertThat(added.value().id()).hasToString("custom:warp-spawn");
        assertThat(customBinds.binds).containsKeys("warp-spawn", "announce");
        assertThat(customBinds.binds.get("announce").runAsServer()).isTrue();
        assertThat(commands()).containsExactly("warp spawn Caio");

        var reloaded = new KeymapRegistry(
                serverBinds,
                customBinds,
                gameActions,
                new FakePlayerData(),
                (player, node) -> true,
                new RecordingLog(),
                ChangeRecorder.NONE);
        reloaded.loadCustom();
        assertThat(reloaded.find(SettingId.of("custom:announce")).orElseThrow().runsAsServer())
                .isTrue();

        assertThat(keymaps.removeCustom("custom:warp-spawn").isSuccess()).isTrue();
        assertThat(keymaps.find(SettingId.of("custom:warp-spawn"))).isEmpty();
        assertThat(customBinds.binds).containsOnlyKeys("announce");
        assertThat(keymaps.addCustom("bad name!", "f", "x", false).error().code())
                .isEqualTo("Keys.InvalidName");
        assertThat(keymaps.register(KeyAction.of("custom", "sneaky").command("op me"))
                        .error()
                        .code())
                .isEqualTo("Keys.ReservedId");
    }

    @Test
    void quotedCommandsAreUnquotedAndAddingAgainReplaces() {
        keymaps.addCustom("announce", "ctrl+r", "\"say {player} pressed it\"", true);
        keymaps.addCustom("announce", "ctrl+e", "'/say edited'", false);
        input.hold(caio, KeySignal.CROUCHING);
        input.press(caio, KeySignal.ABILITY_2);

        assertThat(commands()).containsExactly("say edited");
        assertThat(keymaps.findCustom("custom:announce").orElseThrow())
                .isEqualTo(new CustomKeyBind("announce", "CTRL + E", "say edited", false));
        assertThat(KeyAction.normalizeCommand("  \"/home x\" ")).isEqualTo("home x");
        assertThat(KeyAction.normalizeCommand("say \"hi\"")).isEqualTo("say \"hi\"");
    }

    @Test
    void aReleaseRunsTheReleaseCallbackOfTheActionThatStartedThePress() {
        List<PlayerId> pressed = new ArrayList<>();
        List<Boolean> cancelled = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "charge")
                .onPress(player -> pressed.add(player))
                .onRelease((player, wasCancelled) -> cancelled.add(wasCancelled))
                .defaultKeys(Key.Q));

        input.press(caio, KeySignal.ABILITY_1);
        assertThat(pressed).containsExactly(caio);

        dispatcher.released(caio, KeySignal.ABILITY_1, false);
        assertThat(cancelled).containsExactly(false);

        // A duplicate end for an already-released press does nothing.
        dispatcher.released(caio, KeySignal.ABILITY_1, true);
        assertThat(cancelled).containsExactly(false);
    }

    @Test
    void aReleaseOnlyReachesTheActionThatStartedThePressEvenIfTheBindingChanges() {
        List<PlayerId> firstPressed = new ArrayList<>();
        List<Boolean> firstCancelled = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "first")
                .onPress(player -> firstPressed.add(player))
                .onRelease((player, wasCancelled) -> firstCancelled.add(wasCancelled))
                .defaultKeys(Key.Q));

        input.press(caio, KeySignal.ABILITY_1);
        assertThat(firstPressed).containsExactly(caio);

        // Rebind the same action to a different key mid-hold: the release still reaches it.
        keymaps.register(KeyAction.of("test", "first")
                .onRelease((player, wasCancelled) -> firstCancelled.add(wasCancelled))
                .defaultKeys(Key.R));

        dispatcher.released(caio, KeySignal.ABILITY_1, false);
        assertThat(firstCancelled).containsExactly(false);
    }

    @Test
    void aReleaseWaitsForItsOwnPressEvenWhenBackgroundWorkRunsOutOfOrder() {
        List<Runnable> queued = new ArrayList<>();
        CommandRunner later = new CommandRunner() {
            @Override
            public void runAs(PlayerId player, String command) {}

            @Override
            public void runAsServer(String command) {}

            @Override
            public void runInBackground(String description, Runnable work) {
                queued.add(work);
            }
        };
        KeyDispatcher deferred =
                new KeyDispatcher(keymaps, later, players, (who, command) -> true, clock, new RecordingLog());
        List<String> order = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "tap")
                .onPress(player -> order.add("press"))
                .onRelease((player, cancelled) -> order.add("release"))
                .defaultKeys(Key.Q));

        deferred.pressed(caio, KeySignal.ABILITY_1);
        deferred.released(caio, KeySignal.ABILITY_1, false);
        while (!queued.isEmpty()) {
            queued.removeLast().run();
        }

        assertThat(order).containsExactly("press", "release");
    }

    @Test
    void aPressSkippedByTheCooldownGetsNoRelease() {
        List<Boolean> released = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "tap")
                .onPress(player -> {})
                .onRelease((player, cancelled) -> released.add(cancelled))
                .defaultKeys(Key.Q));

        input.press(caio, KeySignal.ABILITY_1);
        dispatcher.released(caio, KeySignal.ABILITY_1, false);
        input.press(caio, KeySignal.ABILITY_1);
        dispatcher.released(caio, KeySignal.ABILITY_1, false);

        assertThat(released).containsExactly(false);
    }

    @Test
    void aKeyBoundToAnActionWithoutAReleaseCallbackBehavesAsToday() {
        keymaps.register(KeyAction.of("test", "no-release")
                .command("no-release {player}")
                .defaultKeys(Key.Q));

        input.press(caio, KeySignal.ABILITY_1);
        dispatcher.released(caio, KeySignal.ABILITY_1, false);

        assertThat(commands()).containsExactly("no-release Caio");
    }

    @Test
    void aReleaseWithoutAPressDoesNothing() {
        dispatcher.released(caio, KeySignal.ABILITY_1, false);
        dispatcher.released(caio, KeySignal.ABILITY_1, true);
        assertThat(commands()).isEmpty();
    }

    @Test
    void aThrowingReleaseCallbackDoesNotBreakOtherInput() {
        List<Boolean> firstCancelled = new ArrayList<>();
        List<Boolean> secondCancelled = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "boom")
                .command("boom {player}")
                .onRelease((player, wasCancelled) -> {
                    throw new RuntimeException("boom");
                })
                .defaultKeys(Key.Q));
        keymaps.register(KeyAction.of("test", "ok")
                .command("ok {player}")
                .onRelease((player, wasCancelled) -> secondCancelled.add(wasCancelled))
                .defaultKeys(Key.E));

        input.press(caio, KeySignal.ABILITY_1);
        input.press(caio, KeySignal.ABILITY_2);

        dispatcher.released(caio, KeySignal.ABILITY_1, false);
        dispatcher.released(caio, KeySignal.ABILITY_2, false);

        assertThat(secondCancelled).containsExactly(false);
    }

    @Test
    void twoKeysHeldAtOnceEachGetsItsOwnRelease() {
        List<Boolean> firstCancelled = new ArrayList<>();
        List<Boolean> secondCancelled = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "first")
                .command("first {player}")
                .onRelease((player, wasCancelled) -> firstCancelled.add(wasCancelled))
                .defaultKeys(Key.Q));
        keymaps.register(KeyAction.of("test", "second")
                .command("second {player}")
                .onRelease((player, wasCancelled) -> secondCancelled.add(wasCancelled))
                .defaultKeys(Key.E));

        input.press(caio, KeySignal.ABILITY_1);
        input.press(caio, KeySignal.ABILITY_2);

        dispatcher.released(caio, KeySignal.ABILITY_1, false);
        dispatcher.released(caio, KeySignal.ABILITY_2, true);

        assertThat(firstCancelled).containsExactly(false);
        assertThat(secondCancelled).containsExactly(true);
    }

    @Test
    void aSecondPressBeforeTheFirstEndDoesNotDoubleTheRelease() {
        List<Boolean> cancelled = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "charge")
                .command("charge {player}")
                .onRelease((player, wasCancelled) -> cancelled.add(wasCancelled))
                .defaultKeys(Key.Q));

        input.press(caio, KeySignal.ABILITY_1);
        input.press(caio, KeySignal.ABILITY_1);

        dispatcher.released(caio, KeySignal.ABILITY_1, false);

        assertThat(cancelled).containsExactly(false);
    }

    @Test
    void aNewPressForgetsAPressThatNeverEnded() {
        List<Boolean> cancelled = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "charge")
                .command("charge {player}")
                .onRelease((player, wasCancelled) -> cancelled.add(wasCancelled))
                .defaultKeys(Key.CTRL, Key.Q));
        keymaps.register(KeyAction.of("test", "plain").command("plain").defaultKeys(Key.Q));

        dispatcher.held(caio, Set.of(KeySignal.CROUCHING));
        input.press(caio, KeySignal.ABILITY_1);
        dispatcher.held(caio, Set.of());
        input.press(caio, KeySignal.ABILITY_1);
        dispatcher.released(caio, KeySignal.ABILITY_1, false);

        assertThat(cancelled).isEmpty();
    }

    @Test
    void aPlayerLeavingWhileHoldingGetsNoLaterRelease() {
        List<Boolean> cancelled = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "charge")
                .command("charge {player}")
                .onRelease((player, wasCancelled) -> cancelled.add(wasCancelled))
                .defaultKeys(Key.Q));

        input.press(caio, KeySignal.ABILITY_1);
        dispatcher.forget(caio);

        dispatcher.released(caio, KeySignal.ABILITY_1, false);

        assertThat(cancelled).isEmpty();
    }

    @Test
    void anActionRemovedMidHoldIsNotReleased() {
        List<Boolean> cancelled = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "charge")
                .command("charge {player}")
                .onRelease((player, wasCancelled) -> cancelled.add(wasCancelled))
                .defaultKeys(Key.Q));

        input.press(caio, KeySignal.ABILITY_1);
        keymaps.unregister(SettingId.of("test:charge"));

        dispatcher.released(caio, KeySignal.ABILITY_1, false);

        assertThat(cancelled).isEmpty();
    }

    @Test
    void aKeepGameActionActionStillGetsItsRelease() {
        List<Boolean> cancelled = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "keep")
                .command("keep {player}")
                .onRelease((player, wasCancelled) -> cancelled.add(wasCancelled))
                .defaultKeys(Key.Q)
                .keepGameAction());

        input.press(caio, KeySignal.ABILITY_1);

        dispatcher.released(caio, KeySignal.ABILITY_1, false);

        assertThat(cancelled).containsExactly(false);
    }

    @Test
    void everyActionThatFiresOnAPressGetsItsReleaseNotJustTheLast() {
        List<Boolean> firstCancelled = new ArrayList<>();
        List<Boolean> secondCancelled = new ArrayList<>();
        keymaps.register(KeyAction.of("test", "alpha")
                .command("alpha {player}")
                .onRelease((player, wasCancelled) -> firstCancelled.add(wasCancelled))
                .defaultKeys(Key.Q));
        keymaps.register(KeyAction.of("test", "beta")
                .command("beta {player}")
                .onRelease((player, wasCancelled) -> secondCancelled.add(wasCancelled))
                .defaultKeys(Key.Q));

        input.press(caio, KeySignal.ABILITY_1);

        dispatcher.released(caio, KeySignal.ABILITY_1, false);

        assertThat(firstCancelled).containsExactly(false);
        assertThat(secondCancelled).containsExactly(false);
    }

    private List<String> commands() {
        return runner.runs.stream().map(RecordingCommandRunner.Run::command).toList();
    }
}
