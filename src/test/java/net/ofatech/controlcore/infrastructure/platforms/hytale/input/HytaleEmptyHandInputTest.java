package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.protocol.InteractionType;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HytaleEmptyHandInputTest {

    private static final Map<InteractionType, String> GAME =
            Map.of(InteractionType.Primary, "Punch", InteractionType.Ability3, "Use_Nothing");

    @Test
    void everyBindableKeyIsReportedWithAnEmptyHand() {
        Map<InteractionType, String> empty = HytaleEmptyHandInput.reporting("Empty", GAME);

        assertThat(HeldItemKeySystem.KEYS)
                .allSatisfy(key -> assertThat(empty).containsEntry(key, HytaleEmptyHandInput.REPORT));
        assertThat(empty).containsEntry(InteractionType.Primary, "Punch");
    }

    @Test
    void theGamesOwnActionsForBlocksAndItemsStay() {
        Map<InteractionType, String> block =
                HytaleEmptyHandInput.reporting("Block", Map.of(InteractionType.Ability1, "Block_Action"));

        assertThat(block)
                .containsEntry(InteractionType.Ability1, "Block_Action")
                .containsEntry(InteractionType.Ability4, HytaleEmptyHandInput.REPORT)
                .doesNotContainKey(InteractionType.Secondary);
    }
}
