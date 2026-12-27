package net.ofatech.controlcore.domain.model.keys;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.Test;

class KeyActionTest {

    private static final PlayerId PLAYER = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void onReleaseStoresAndReturnsTheCallback() {
        KeyAction action =
                KeyAction.of("test", "release-me").onPress(player -> {}).onRelease((player, cancelled) -> {});

        assertThat(action.onRelease().isPresent()).isTrue();
        assertThat(action.onPress().isPresent()).isTrue();
    }

    @Test
    void onReleaseIsAbsentByDefault() {
        KeyAction action = KeyAction.of("test", "no-release").onPress(player -> {});

        assertThat(action.onRelease().isPresent()).isFalse();
    }

    @Test
    void releaseCallbackReceivesThePlayerAndCancelledFlag() {
        final PlayerId[] seen = new PlayerId[1];
        final boolean[] cancelled = new boolean[1];
        KeyAction action = KeyAction.of("test", "release-me")
                .onPress(player -> {})
                .onRelease((player, wasCancelled) -> {
                    seen[0] = player;
                    cancelled[0] = wasCancelled;
                });

        action.onRelease().get().accept(PLAYER, true);

        assertThat(seen[0]).isEqualTo(PLAYER);
        assertThat(cancelled[0]).isTrue();
    }

    @Test
    void everyExistingConstructorAndFactoryStillCompiles() {
        KeyAction a1 = KeyAction.of("mod", "act");
        KeyAction a2 = new KeyAction(
                SettingId.of("mod:act"),
                Text.of("name"),
                Text.of("desc"),
                Optional.<String>empty(),
                Optional.<Consumer<PlayerId>>empty(),
                KeyBinds.UNBOUND,
                true,
                false,
                Optional.<String>empty());
        KeyAction a3 = new KeyAction(
                SettingId.of("mod:act"),
                Text.of("name"),
                Text.of("desc"),
                Optional.<String>empty(),
                Optional.<Consumer<PlayerId>>empty(),
                KeyBinds.UNBOUND,
                true,
                false,
                Optional.<String>empty(),
                Duration.ofMillis(100),
                Optional.<BiConsumer<PlayerId, Boolean>>empty());
        assertThat(a1.id()).isEqualTo(a2.id());
        assertThat(a2.repeatCooldown()).isNotEqualTo(a3.repeatCooldown());
    }

    @Test
    void theConstructorFromBeforeReleaseCallbacksStillWorks() {
        KeyAction base = KeyAction.of("test", "old");

        KeyAction old = new KeyAction(
                base.id(),
                base.nameText(),
                base.descriptionText(),
                base.command(),
                base.onPress(),
                base.defaultKeys(),
                base.blocksGameAction(),
                base.runsAsServer(),
                base.permission(),
                base.repeatCooldown());

        org.assertj.core.api.Assertions.assertThat(old).isEqualTo(base);
    }
}
