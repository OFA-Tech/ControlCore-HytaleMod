package net.ofatech.controlcore.application.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlayerContext;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.FakePlayers;
import net.ofatech.controlcore.fakes.FakeSettingLayers;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class SettingDependenciesTest {

    private static final SettingId FEATURE = SettingId.of("homes:feature");
    private static final SettingId LIMIT = SettingId.of("homes:limit");

    private final RecordingLog log = new RecordingLog();
    private final DomainEventBus bus = new DomainEventBus(log);
    private final SettingsRegistry registry = new SettingsRegistry(
            new FakeSettingStore(),
            new FakePlayerData(),
            bus,
            bus,
            log,
            new ModNames(),
            new FakePlayerContext(),
            new FakePlayers(),
            new FakeSettingLayers());
    private final PlayerId alice = PlayerId.of(UUID.randomUUID());
    private final PlayerId bob = PlayerId.of(UUID.randomUUID());

    private Setting<Boolean> feature() {
        return registry.register(SettingDefinition.server("homes", "feature", SettingType.bool(), false))
                .value();
    }

    private Setting<Integer> limit() {
        return registry.register(SettingDefinition.server("homes", "limit", SettingType.integer(1, 50), 3)
                        .enabledWhen("homes:feature"))
                .value();
    }

    @Test
    void aSettingIsChangedOnlyWhileTheOneItDependsOnIsOnAndKeepsItsValueMeanwhile() {
        Setting<Boolean> feature = feature();
        Setting<Integer> limit = limit();
        feature.set(true);
        limit.set(9);

        feature.set(false);

        assertThat(limit.get()).as("a saved value is kept while disabled").isEqualTo(9);
        var snapshot = registry.read(LIMIT, Optional.empty()).value();
        assertThat(snapshot.disabledBy())
                .hasValueSatisfying(off -> assertThat(off.id()).isEqualTo(FEATURE));
        assertThat(snapshot.value()).isEqualTo("9");
        assertThat(snapshot.overridden()).isTrue();

        feature.set(true);

        assertThat(registry.read(LIMIT, Optional.empty()).value().disabledBy()).isEmpty();
        assertThat(limit.get()).isEqualTo(9);
        assertThat(limit.set(12).isSuccess()).isTrue();
        assertThat(limit.get()).isEqualTo(12);
    }

    @Test
    void everyWayOfChangingItIsRefusedWithOneReasonWhileItIsDisabled() {
        feature();
        Setting<Integer> limit = limit();

        Result<?> byText = registry.write(LIMIT, Optional.empty(), "7");
        Result<?> byValue = limit.set(7);
        Result<?> byReset = registry.reset(LIMIT, Optional.empty());
        Result<?> byHandleReset = limit.reset();

        for (Result<?> refused : java.util.List.of(byText, byValue, byReset, byHandleReset)) {
            assertThat(refused.isFailure()).isTrue();
            assertThat(refused.error().code()).isEqualTo("Settings.Disabled");
            assertThat(refused.error().message().key()).contains("controlcore.errors.settings.disabled");
            assertThat(refused.error().message().params()).containsEntry("other", "homes:feature");
        }
        assertThat(limit.get()).isEqualTo(3);
        assertThat(registry.snapshot(
                        net.ofatech.controlcore.domain.model.settings.SettingScope.SERVER, Optional.empty()))
                .filteredOn(snapshot -> snapshot.id().equals(LIMIT))
                .singleElement()
                .satisfies(snapshot -> assertThat(snapshot.disabledBy()).isPresent());
    }

    @Test
    void aSettingThatDependsOnAnotherThatDependsOnAnotherFollowsTheChain() {
        Setting<Boolean> top = registry.register(SettingDefinition.server("m", "top", SettingType.bool(), true))
                .value();
        registry.register(SettingDefinition.server("m", "middle", SettingType.bool(), true)
                .enabledWhen("m:top"));
        registry.register(
                SettingDefinition.server("m", "leaf", SettingType.bool(), false).enabledWhen("m:middle"));
        SettingId leaf = SettingId.of("m:leaf");

        assertThat(registry.read(leaf, Optional.empty()).value().disabledBy()).isEmpty();

        top.set(false);

        assertThat(registry.read(leaf, Optional.empty()).value().disabledBy())
                .hasValueSatisfying(off -> assertThat(off.id()).isEqualTo(SettingId.of("m:top")));
        assertThat(registry.write(leaf, Optional.empty(), "true").error().code())
                .isEqualTo("Settings.Disabled");
    }

    @Test
    void aMissingDependencyIsALogWarningAndNeverALockedSetting() {
        Setting<Integer> limit = limit();

        assertThat(limit.set(5).isSuccess()).isTrue();
        assertThat(limit.set(6).isSuccess()).isTrue();

        assertThat(registry.read(LIMIT, Optional.empty()).value().disabledBy()).isEmpty();
        assertThat(log.lines)
                .filteredOn(line -> line.contains("homes:feature is not registered"))
                .hasSize(1);
        assertThat(log.contains("homes:limit stays enabled")).isTrue();
    }

    @Test
    void aCircleOfDependenciesIsALogWarningAndLocksNoneOfThem() {
        Setting<Boolean> first = registry.register(SettingDefinition.server("c", "first", SettingType.bool(), false)
                        .enabledWhen("c:second"))
                .value();
        Setting<Boolean> second = registry.register(SettingDefinition.server("c", "second", SettingType.bool(), false)
                        .enabledWhen("c:first"))
                .value();

        assertThat(first.set(true).isSuccess()).isTrue();
        assertThat(second.set(true).isSuccess()).isTrue();
        assertThat(first.set(false).isSuccess()).isTrue();
        assertThat(second.set(false).isSuccess()).isTrue();

        assertThat(registry.read(SettingId.of("c:first"), Optional.empty())
                        .value()
                        .disabledBy())
                .isEmpty();
        assertThat(registry.read(SettingId.of("c:second"), Optional.empty())
                        .value()
                        .disabledBy())
                .isEmpty();
        assertThat(log.contains("depends on this setting again")).isTrue();
    }

    @Test
    void aSettingThatDependsOnItselfIsALogWarningAndNotLocked() {
        Setting<Boolean> own = registry.register(SettingDefinition.server("c", "own", SettingType.bool(), false)
                        .enabledWhen("c:own"))
                .value();

        assertThat(own.set(true).isSuccess()).isTrue();
        assertThat(own.set(false).isSuccess()).isTrue();
        assertThat(log.contains("depends on this setting again")).isTrue();
    }

    @Test
    void aDependencyThatIsNotOnOffOrIsAPlayerPreferenceUnderAServerSettingIsAWarningToo() {
        registry.register(SettingDefinition.server("d", "number", SettingType.integer(0, 5), 0));
        registry.register(SettingDefinition.player("d", "pref", SettingType.bool(), false));
        Setting<Boolean> underNumber = registry.register(SettingDefinition.server("d", "a", SettingType.bool(), false)
                        .enabledWhen("d:number"))
                .value();
        Setting<Boolean> underPref = registry.register(SettingDefinition.server("d", "b", SettingType.bool(), false)
                        .enabledWhen("d:pref"))
                .value();

        assertThat(underNumber.set(true).isSuccess()).isTrue();
        assertThat(underPref.set(true).isSuccess()).isTrue();

        assertThat(log.contains("d:number is not an on/off setting")).isTrue();
        assertThat(log.contains("d:pref is a player preference")).isTrue();
    }

    @Test
    void aPlayerPreferenceFollowsThePreferenceOfThatPlayer() {
        Setting<Boolean> master = registry.register(SettingDefinition.player("p", "master", SettingType.bool(), false))
                .value();
        registry.register(SettingDefinition.player("p", "detail", SettingType.integer(1, 9), 2)
                .enabledWhen("p:master"));
        SettingId detail = SettingId.of("p:detail");
        master.set(alice, true);

        assertThat(registry.write(detail, Optional.of(alice), "8").isSuccess()).isTrue();
        assertThat(registry.write(detail, Optional.of(bob), "8").error().code()).isEqualTo("Settings.Disabled");
        assertThat(registry.read(detail, Optional.of(bob)).value().disabledBy()).isPresent();
        assertThat(registry.read(detail, Optional.of(alice)).value().disabledBy())
                .isEmpty();
    }

    @Test
    void aPlayerPreferenceMayDependOnAServerSetting() {
        Setting<Boolean> server = registry.register(SettingDefinition.server("p", "allowed", SettingType.bool(), false))
                .value();
        registry.register(
                SettingDefinition.player("p", "own", SettingType.bool(), false).enabledWhen("p:allowed"));
        SettingId own = SettingId.of("p:own");

        assertThat(registry.write(own, Optional.of(alice), "true").error().code())
                .isEqualTo("Settings.Disabled");

        server.set(true);

        assertThat(registry.write(own, Optional.of(alice), "true").isSuccess()).isTrue();
    }

    @Test
    void aDependencyRegisteredAfterTheSettingIsFoundAtOnce() {
        Setting<Integer> limit = limit();
        Setting<Boolean> feature = feature();

        assertThat(limit.set(4).error().code()).isEqualTo("Settings.Disabled");

        feature.set(true);

        assertThat(limit.set(4).isSuccess()).isTrue();
    }

    @Test
    void aModRuleChecksAChangeAgainstAnotherSettingOnEveryPath() {
        Setting<Integer> low = registry.register(SettingDefinition.server("r", "low", SettingType.integer(0, 100), 10))
                .value();
        Setting<Integer> high = registry.register(
                        SettingDefinition.server("r", "high", SettingType.integer(0, 100), 50))
                .value();

        var accepted = registry.requireFromMod(
                SettingId.of("r:low"),
                value -> Integer.parseInt(value) < high.get()
                        ? Result.success()
                        : Result.failure(
                                net.ofatech.controlcore.domain.result.Error.validation("R.TooHigh", "Too high.")));

        assertThat(accepted.isSuccess()).isTrue();
        assertThat(low.set(20).isSuccess()).isTrue();
        assertThat(low.set(60).error().code()).isEqualTo("R.TooHigh");
        assertThat(registry.write(SettingId.of("r:low"), Optional.empty(), "70")
                        .error()
                        .code())
                .isEqualTo("R.TooHigh");
        assertThat(low.get()).isEqualTo(20);
    }

    @Test
    void aModRuleThatThrowsIsLoggedAndLetsTheChangeThrough() {
        Setting<Integer> low = registry.register(SettingDefinition.server("r", "low", SettingType.integer(0, 100), 10))
                .value();
        registry.requireFromMod(SettingId.of("r:low"), value -> {
            throw new IllegalStateException("broken");
        });

        assertThat(low.set(20).isSuccess()).isTrue();
        assertThat(log.contains("The rule on setting r:low threw")).isTrue();
    }

    @Test
    void aModCannotPutARuleOnControlCoresOwnSettingOrOnAnUnknownOne() {
        assertThat(registry.requireFromMod(SettingId.of("controlcore:anything"), value -> Result.success())
                        .error()
                        .code())
                .isEqualTo("Settings.OwnSetting");
        assertThat(registry.requireFromMod(SettingId.of("nope:nothing"), value -> Result.success())
                        .error()
                        .code())
                .isEqualTo("Settings.UnknownSetting");
    }
}
