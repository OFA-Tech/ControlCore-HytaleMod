package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.DefaultsApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.api.SnapshotsApi;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A snapshot, a profile and a reset to defaults end in exactly the saved values, whatever the switches say. */
class SettingRestoreRuntimeTest extends RuntimeTestBase {

    private SettingsApi settings;
    private SnapshotsApi snapshots;
    private PlayerInfo admin;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        settings = ControlCoreApi.get().settings();
        snapshots = ControlCoreApi.get().snapshots();
    }

    /** One switch and one setting that needs it, in a mod whose ids sort the dependent first or second. */
    private record Pair(Setting<Boolean> feature, Setting<Integer> limit) {

        /** Leaves the switch as asked and the dependent at the value it had while the switch was on. */
        void set(boolean on, int value) {
            feature.set(true);
            limit.set(value);
            feature.set(on);
        }
    }

    private Pair pair(String mod, boolean dependentSortsFirst) {
        String switchName = dependentSortsFirst ? "z-feature" : "a-feature";
        String limitName = dependentSortsFirst ? "a-limit" : "z-limit";
        var feature = settings.register(SettingDefinition.server(mod, switchName, SettingType.bool(), false))
                .value();
        var limit = settings.register(SettingDefinition.server(mod, limitName, SettingType.integer(1, 99), 3)
                        .enabledWhen(mod + ":" + switchName))
                .value();
        return new Pair(feature, limit);
    }

    private String save(String name, SnapshotsApi.Part part, String mod) {
        var saved = snapshots.save(name, Set.of(part), Optional.ofNullable(mod));
        assertThat(saved.isSuccess()).as("save " + name).isTrue();
        return name;
    }

    private String restore(String name) {
        Result<String> restored = snapshots.restore(name);
        assertThat(restored.isSuccess()).isTrue();
        return restored.value();
    }

    @Test
    void aSnapshotThatTurnsTheSwitchOnComesBackWholeInEitherOrder() {
        for (boolean dependentFirst : new boolean[] {true, false}) {
            String mod = dependentFirst ? "first" : "second";
            Pair homes = pair(mod, dependentFirst);
            homes.set(true, 9);
            save("on-" + mod, SnapshotsApi.Part.SETTINGS, mod);
            homes.set(false, 4);

            String text = restore("on-" + mod);

            assertThat(text).as(mod).contains("0 failed");
            assertThat(homes.feature().get()).as(mod + " switch").isTrue();
            assertThat(homes.limit().get()).as(mod + " dependent").isEqualTo(9);
        }
    }

    @Test
    void aSnapshotThatTurnsTheSwitchOffComesBackWholeInEitherOrder() {
        for (boolean dependentFirst : new boolean[] {true, false}) {
            String mod = dependentFirst ? "first" : "second";
            Pair homes = pair(mod, dependentFirst);
            homes.set(false, 9);
            save("off-" + mod, SnapshotsApi.Part.SETTINGS, mod);
            homes.set(true, 4);

            String text = restore("off-" + mod);

            assertThat(text).as(mod).contains("0 failed");
            assertThat(homes.feature().get()).as(mod + " switch").isFalse();
            assertThat(homes.limit().get()).as(mod + " dependent").isEqualTo(9);
        }
    }

    @Test
    void aSnapshotWithTheSwitchOffNowAndThenStillBringsBackTheDependentValue() {
        for (boolean dependentFirst : new boolean[] {true, false}) {
            String mod = dependentFirst ? "first" : "second";
            Pair homes = pair(mod, dependentFirst);
            homes.set(false, 9);
            save("both-off-" + mod, SnapshotsApi.Part.SETTINGS, mod);
            homes.set(false, 4);

            String text = restore("both-off-" + mod);

            assertThat(text).as(mod).contains("0 failed");
            assertThat(homes.feature().get()).isFalse();
            assertThat(homes.limit().get()).as(mod + " dependent while off").isEqualTo(9);
        }
    }

    @Test
    void aChainOfThreeComesBackWhole() {
        var c = settings.register(SettingDefinition.server("chain", "c", SettingType.bool(), false))
                .value();
        var b = settings.register(SettingDefinition.server("chain", "b", SettingType.bool(), false)
                        .enabledWhen("chain:c"))
                .value();
        var a = settings.register(SettingDefinition.server("chain", "a", SettingType.integer(1, 99), 3)
                        .enabledWhen("chain:b"))
                .value();
        c.set(true);
        b.set(true);
        a.set(9);
        save("chain", SnapshotsApi.Part.SETTINGS, "chain");
        a.set(4);
        b.set(false);
        c.set(false);

        String text = restore("chain");

        assertThat(text).contains("0 failed");
        assertThat(c.get()).isTrue();
        assertThat(b.get()).isTrue();
        assertThat(a.get()).isEqualTo(9);
    }

    @Test
    void aPlayersPreferencesComeBackWholeToo() {
        var master = settings.register(SettingDefinition.player("prefs", "z-master", SettingType.bool(), false))
                .value();
        var detail = settings.register(SettingDefinition.player("prefs", "a-detail", SettingType.integer(1, 99), 2)
                        .enabledWhen("prefs:z-master"))
                .value();
        var me = admin.id();
        master.set(me, true);
        detail.set(me, 9);
        save("prefs", SnapshotsApi.Part.PLAYERS, null);
        detail.set(me, 4);
        master.set(me, false);

        String text = restore("prefs");

        assertThat(text).contains("0 failed");
        assertThat(master.get(me)).isTrue();
        assertThat(detail.get(me)).isEqualTo(9);
    }

    @Test
    void resettingAGroupToDefaultsEndsInTheDefaultsInEitherOrderAndTellsWhatItDid() {
        for (boolean dependentFirst : new boolean[] {true, false}) {
            String mod = dependentFirst ? "first" : "second";
            Pair homes = pair(mod, dependentFirst);
            homes.set(true, 9);
            var before = settings.read(homes.limit().definition().id(), Optional.empty())
                    .value();
            assertThat(before.overridden()).isTrue();

            Result<String> reset =
                    ControlCoreApi.get().defaults().restore(DefaultsApi.Section.MOD_SETTINGS, Optional.empty(), mod);

            assertThat(reset.isSuccess()).isTrue();
            assertThat(homes.feature().get()).as(mod + " switch").isFalse();
            assertThat(homes.limit().get()).as(mod + " dependent").isEqualTo(3);
            assertThat(settings.read(homes.limit().definition().id(), Optional.empty())
                            .value()
                            .overridden())
                    .as(mod + " is no longer stored")
                    .isFalse();
        }
    }

    @Test
    void aResetThatEndsOnADefaultBreakingAModRuleSaysWhichSettingsStayAsTheyWere() {
        Range range = range(30, 60);
        assertThat(settings.require(
                                SettingId.of("zones:low"),
                                value -> Integer.parseInt(value) >= 20
                                        ? Result.success()
                                        : Result.failure(Error.validation("Zones.Floor", "Low may not go under 20.")))
                        .isSuccess())
                .isTrue();

        Result<String> reset =
                ControlCoreApi.get().defaults().restore(DefaultsApi.Section.MOD_SETTINGS, Optional.empty(), "zones");

        assertThat(reset.isSuccess()).isTrue();
        assertThat(reset.value()).contains("Put 1 row(s)").contains("Not put back: zones:low");
        assertThat(range.low().get())
                .as("kept: its default would break the rule")
                .isEqualTo(30);
        assertThat(range.high().get()).as("high went back to its default").isEqualTo(50);
    }

    @Test
    void switchingToAProfileBringsBackTheDependentValueWhateverTheSwitchesSay() {
        Pair homes = pair("profiled", true);
        homes.set(false, 9);
        var profiles = ControlCoreApi.get().profiles();
        save("night-setup", SnapshotsApi.Part.SETTINGS, "profiled");
        assertThat(profiles.mark("night-setup").isSuccess()).isTrue();
        homes.set(false, 4);

        Result<String> switched = profiles.switchTo("night-setup");

        assertThat(switched.isSuccess()).isTrue();
        assertThat(switched.value()).contains("0 failed");
        assertThat(homes.feature().get()).isFalse();
        assertThat(homes.limit().get()).isEqualTo(9);
    }

    @Test
    void aSettingLeftOutOfTheSnapshotIsResetEvenWhileItsSwitchIsOff() {
        Pair homes = pair("left", true);
        save("empty", SnapshotsApi.Part.SETTINGS, "left");
        homes.set(false, 9);

        String text = restore("empty");

        assertThat(text).contains("0 failed");
        assertThat(homes.limit().get()).isEqualTo(3);
        assertThat(homes.feature().get()).isFalse();
    }

    private record Range(Setting<Integer> low, Setting<Integer> high) {}

    /** A mod's own rules: low stays below high and high above low. The snapshot is taken first, without them. */
    private Range range(int low, int high) {
        var l = settings.register(SettingDefinition.server("zones", "low", SettingType.integer(0, 100), 10))
                .value();
        var h = settings.register(SettingDefinition.server("zones", "high", SettingType.integer(0, 100), 50))
                .value();
        l.set(low);
        h.set(high);
        return new Range(l, h);
    }

    private void rules(Range range) {
        assertThat(settings.require(
                                SettingId.of("zones:low"),
                                value -> Integer.parseInt(value) < range.high().get()
                                        ? Result.success()
                                        : Result.failure(Error.validation("Zones.Order", "Low must stay below high.")))
                        .isSuccess())
                .isTrue();
        assertThat(settings.require(
                                SettingId.of("zones:high"),
                                value -> Integer.parseInt(value) > range.low().get()
                                        ? Result.success()
                                        : Result.failure(Error.validation("Zones.Order", "High must stay above low.")))
                        .isSuccess())
                .isTrue();
    }

    @Test
    void aModRuleBetweenTwoSettingsJudgesTheEndStateWhenTheRangeMovesUp() {
        Range range = range(20, 60);
        save("up", SnapshotsApi.Part.SETTINGS, "zones");
        range.low().set(10);
        range.high().set(15);
        rules(range);

        String text = restore("up");

        assertThat(text).contains("0 failed");
        assertThat(range.low().get()).isEqualTo(20);
        assertThat(range.high().get()).isEqualTo(60);
    }

    @Test
    void aModRuleBetweenTwoSettingsJudgesTheEndStateWhenTheRangeMovesDown() {
        Range range = range(5, 10);
        save("down", SnapshotsApi.Part.SETTINGS, "zones");
        range.low().set(50);
        range.high().set(60);
        rules(range);

        String text = restore("down");

        assertThat(text).contains("0 failed");
        assertThat(range.low().get()).isEqualTo(5);
        assertThat(range.high().get()).isEqualTo(10);
    }

    @Test
    void anEndStateThatBreaksTheModRuleRefusesThoseSettingsAndNamesThem() {
        Range range = range(70, 60);
        save("broken", SnapshotsApi.Part.SETTINGS, "zones");
        range.low().set(10);
        range.high().set(15);
        rules(range);

        String text = restore("broken");

        assertThat(text).contains("0 change(s)").contains("2 failed");
        assertThat(range.low().get()).as("kept as it was").isEqualTo(10);
        assertThat(range.high().get()).isEqualTo(15);
        assertThat(text).contains("high").contains("High must stay above low.");
        assertThat(platform.log.lines).anyMatch(line -> line.contains("failed (Zones.Order)"));
    }

    @Test
    void oneRefusedSettingOfSeveralLeavesTheOthersRestored() {
        Range range = range(70, 60);
        Pair homes = pair("zones", true);
        homes.set(true, 9);
        save("mixed", SnapshotsApi.Part.SETTINGS, "zones");
        range.low().set(10);
        range.high().set(15);
        homes.set(false, 4);
        rules(range);

        String text = restore("mixed");

        assertThat(text).contains("2 failed");
        assertThat(homes.feature().get()).isTrue();
        assertThat(homes.limit().get()).isEqualTo(9);
        assertThat(range.low().get()).isEqualTo(10);
    }

    @Test
    void oneChangeOfOneSettingIsStillRefusedWhileItsSwitchIsOffAndModRulesStillApply() {
        Pair homes = pair("alone", true);
        homes.set(false, 9);
        Range range = range(20, 60);
        rules(range);

        assertThat(homes.limit().set(5).error().code()).isEqualTo("Settings.Disabled");
        assertThat(settings.write(homes.limit().definition().id(), Optional.empty(), "5")
                        .error()
                        .code())
                .isEqualTo("Settings.Disabled");
        assertThat(range.low().set(70).error().code()).isEqualTo("Zones.Order");
        assertThat(range.low().get()).isEqualTo(20);
    }

    @Test
    void aListenerThatRunsDuringARestoreStillMayNotChangeADisabledSetting() {
        Pair homes = pair("listen", true);
        homes.set(true, 9);
        save("listen", SnapshotsApi.Part.SETTINGS, "listen");
        homes.set(false, 4);
        Pair elsewhere = pair("elsewhere", true);
        elsewhere.set(false, 6);
        var answers = new java.util.ArrayList<String>();
        var subscription = settings.onAnyChange(changed -> {
            if (changed.id().namespace().equals("listen")) {
                var tried = elsewhere.limit().set(7);
                answers.add(tried.isFailure() ? tried.error().code() : "ACCEPTED");
            }
        });
        try {
            restore("listen");
        } finally {
            subscription.close();
        }

        assertThat(answers).isNotEmpty().containsOnly("Settings.Disabled");
        assertThat(elsewhere.limit().get()).isEqualTo(6);
    }

    @Test
    void rollingBackOneDependentSettingWhileItsSwitchIsOffIsRefusedWithTheClearReason() {
        Pair homes = pair("undo", true);
        homes.feature().set(true);
        homes.limit().set(5);
        homes.limit().set(9);
        HistoryApi history = ControlCoreApi.get().history();
        HistoryApi.Change change = history.list(Optional.of(HistoryApi.Kind.SETTING), "undo:a-limit", 5)
                .getFirst();
        homes.feature().set(false);

        Result<?> undone = history.rollback(change.id());

        assertThat(undone.isFailure()).isTrue();
        assertThat(undone.error().code()).isEqualTo("Settings.Disabled");
        assertThat(homes.limit().get()).isEqualTo(9);

        homes.feature().set(true);

        assertThat(history.rollback(change.id()).isSuccess()).isTrue();
        assertThat(homes.limit().get()).isEqualTo(5);
    }
}
