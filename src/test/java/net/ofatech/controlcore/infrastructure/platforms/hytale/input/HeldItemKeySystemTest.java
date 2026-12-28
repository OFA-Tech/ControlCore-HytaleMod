package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.modules.interaction.Interactions;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HeldItemKeySystemTest {

    private static final InteractionType KEY = InteractionType.Ability2;

    private final Interactions interactions = new Interactions();

    @Test
    void anUnansweredKeyIsReportedUntilTheItemAnswersIt() {
        assertThat(HeldItemKeySystem.differs(null, KEY, HytaleEmptyHandInput.REPORT))
                .isTrue();

        HeldItemKeySystem.update(interactions, KEY, HytaleEmptyHandInput.REPORT);
        assertThat(interactions.getInteractionId(KEY)).isEqualTo(HytaleEmptyHandInput.REPORT);
        assertThat(HeldItemKeySystem.differs(interactions, KEY, HytaleEmptyHandInput.REPORT))
                .isFalse();

        HeldItemKeySystem.update(interactions, KEY, null);
        assertThat(interactions.isEmpty()).isTrue();
        assertThat(HeldItemKeySystem.differs(interactions, KEY, null)).isFalse();
    }

    @Test
    void anotherModsOverrideIsNeverTouched() {
        interactions.setInteractionId(KEY, "Other_Mod");

        HeldItemKeySystem.update(interactions, KEY, HytaleEmptyHandInput.REPORT);
        HeldItemKeySystem.update(interactions, KEY, null);

        assertThat(interactions.getInteractionId(KEY)).isEqualTo("Other_Mod");
    }

    @Test
    void aGameModeThatBlocksEveryKeyStaysBlocked() {
        HeldItemKeySystem.update(interactions, KEY, HytaleEmptyHandInput.REPORT);
        interactions.setOverrideAll(true);

        HeldItemKeySystem.update(interactions, KEY, HytaleEmptyHandInput.REPORT);

        assertThat(interactions.getInteractionId(KEY)).isNull();
    }

    @Test
    void onlyKeysTheHeldItemDoesNotAnswerAreUnanswered() {
        Map<InteractionType, String> sword = Map.of(InteractionType.Ability1, "Sword_Signature");

        assertThat(HeldItemKeySystem.unanswered(InteractionType.Ability1, false, true, sword))
                .isFalse();
        assertThat(HeldItemKeySystem.unanswered(InteractionType.Ability4, false, true, sword))
                .isTrue();
        assertThat(HeldItemKeySystem.unanswered(InteractionType.Dodge, false, false, Map.of()))
                .isFalse();
    }

    @Test
    void aUsableRuneKeepsItsKey() {
        assertThat(HeldItemKeySystem.unanswered(KEY, true, true, Map.of())).isFalse();
        assertThat(HeldItemKeySystem.unanswered(KEY, true, false, Map.of())).isTrue();
    }

    @Test
    void aKeyThatStartsOrStopsChargingIsSwitched() {
        HeldItemKeySystem.update(interactions, KEY, HytaleEmptyHandInput.REPORT);
        HeldItemKeySystem.update(interactions, KEY, HytaleEmptyHandInput.CHARGE);
        assertThat(interactions.getInteractionId(KEY)).isEqualTo(HytaleEmptyHandInput.CHARGE);

        HeldItemKeySystem.update(interactions, KEY, HytaleEmptyHandInput.REPORT);
        assertThat(interactions.getInteractionId(KEY)).isEqualTo(HytaleEmptyHandInput.REPORT);
    }

    @Test
    void onlyAChargingKeyIsOverriddenOverAnEmptyHand() {
        assertThat(HeldItemKeySystem.override(false, true, true)).isEqualTo(HytaleEmptyHandInput.CHARGE);
        assertThat(HeldItemKeySystem.override(false, true, false)).isNull();
        assertThat(HeldItemKeySystem.override(true, false, false)).isEqualTo(HytaleEmptyHandInput.REPORT);
        assertThat(HeldItemKeySystem.override(true, false, true)).isEqualTo(HytaleEmptyHandInput.CHARGE);
        assertThat(HeldItemKeySystem.override(false, false, true)).isNull();
    }
}
