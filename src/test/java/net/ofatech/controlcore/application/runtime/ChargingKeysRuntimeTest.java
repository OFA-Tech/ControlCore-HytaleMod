package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.keys.Key;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.keys.KeySignal;
import net.ofatech.controlcore.domain.ports.game.InputProbe;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ChargingKeysRuntimeTest extends RuntimeTestBase {

    private PlayerId caio;
    private PlayerId other;

    @BeforeEach
    void join() {
        runtime.setup();
        runtime.start();
        caio = platform.players.join("Caio").id();
        other = platform.players.join("Other").id();
    }

    private boolean charges(PlayerId player, KeySignal key) {
        return platform.charges.test(player, key);
    }

    private void register(KeyAction action) {
        assertThat(ControlCoreApi.get().keymaps().register(action).isSuccess()).isTrue();
    }

    @Test
    void anActionWithOnlyAPressKeepsTheKeyInstant() {
        register(KeyAction.of("test", "tap").onPress(player -> {}).defaultKeys(Key.Q));

        assertThat(charges(caio, KeySignal.ABILITY_1)).isFalse();
    }

    @Test
    void anActionWithAReleaseOnAnyModifierVariantChargesItsKey() {
        register(KeyAction.of("test", "hold")
                .onPress(player -> {})
                .onRelease((player, cancelled) -> {})
                .defaultKeys(Key.CTRL, Key.Q));

        assertThat(charges(caio, KeySignal.ABILITY_1)).isTrue();
        assertThat(charges(caio, KeySignal.ABILITY_2)).isFalse();
    }

    @Test
    void rebindingMovesTheChargeForThatPlayerOnly() {
        KeyAction hold = KeyAction.of("test", "hold")
                .onPress(player -> {})
                .onRelease((player, cancelled) -> {})
                .defaultKeys(Key.Q);
        register(hold);

        ControlCoreApi.get().keymaps().bind(hold.id(), caio, "E");

        assertThat(charges(caio, KeySignal.ABILITY_1)).isFalse();
        assertThat(charges(caio, KeySignal.ABILITY_2)).isTrue();
        assertThat(charges(other, KeySignal.ABILITY_1)).isTrue();
        assertThat(charges(other, KeySignal.ABILITY_2)).isFalse();
    }

    @Test
    void theProbeChargesAllFourAbilitiesForItsPlayerOnly() {
        InputProbe probe = platform.probe;
        probe.toggle(caio);

        assertThat(KeySignal.values())
                .filteredOn(key -> charges(caio, key))
                .containsExactly(KeySignal.ABILITY_1, KeySignal.ABILITY_2, KeySignal.ABILITY_3, KeySignal.ABILITY_4);
        assertThat(charges(other, KeySignal.ABILITY_1)).isFalse();

        probe.toggle(caio);
        assertThat(charges(caio, KeySignal.ABILITY_1)).isFalse();
    }
}
