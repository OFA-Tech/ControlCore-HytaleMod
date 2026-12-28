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

        // Ability keys 1 to 4 get the charging action, Secondary and Dodge keep the report action,
        // unless the game already answers the key.
        assertThat(empty).containsEntry(InteractionType.Ability1, HytaleEmptyHandInput.REPORT);
        assertThat(empty).containsEntry(InteractionType.Ability2, HytaleEmptyHandInput.REPORT);
        assertThat(empty).containsEntry(InteractionType.Ability4, HytaleEmptyHandInput.REPORT);
        assertThat(empty).containsEntry(InteractionType.Secondary, HytaleEmptyHandInput.REPORT);
        assertThat(empty).containsEntry(InteractionType.Dodge, HytaleEmptyHandInput.REPORT);
        assertThat(empty).containsEntry(InteractionType.Primary, "Punch");
        assertThat(empty).containsEntry(InteractionType.Ability3, HytaleEmptyHandInput.REPORT);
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
