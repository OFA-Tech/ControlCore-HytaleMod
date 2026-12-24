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
        assertThat(HeldItemKeySystem.differs(null, KEY, true)).isTrue();

        HeldItemKeySystem.update(interactions, KEY, true);
        assertThat(interactions.getInteractionId(KEY)).isEqualTo(HytaleEmptyHandInput.REPORT);
        assertThat(HeldItemKeySystem.differs(interactions, KEY, true)).isFalse();

        HeldItemKeySystem.update(interactions, KEY, false);
        assertThat(interactions.isEmpty()).isTrue();
        assertThat(HeldItemKeySystem.differs(interactions, KEY, false)).isFalse();
    }

    @Test
    void anotherModsOverrideIsNeverTouched() {
        interactions.setInteractionId(KEY, "Other_Mod");

        HeldItemKeySystem.update(interactions, KEY, true);
        HeldItemKeySystem.update(interactions, KEY, false);

        assertThat(interactions.getInteractionId(KEY)).isEqualTo("Other_Mod");
    }

    @Test
    void aGameModeThatBlocksEveryKeyStaysBlocked() {
        HeldItemKeySystem.update(interactions, KEY, true);
        interactions.setOverrideAll(true);

        HeldItemKeySystem.update(interactions, KEY, true);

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
}
