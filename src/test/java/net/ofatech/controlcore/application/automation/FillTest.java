package net.ofatech.controlcore.application.automation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FillTest {

    @Test
    void aPlaceholderInsideAnInsertedValueIsNeverExpandedWhateverTheOrderOfTheValues() {
        for (boolean playerFirst : new boolean[] {true, false}) {
            Map<String, String> values = new LinkedHashMap<>();
            if (playerFirst) {
                values.put("player", "{online}");
                values.put("online", "7");
            } else {
                values.put("online", "7");
                values.put("player", "{online}");
            }

            assertThat(AutomationService.fill("{player} of {online}", values))
                    .as("player first: " + playerFirst)
                    .isEqualTo("{online} of 7");
        }
    }

    @Test
    void anUnknownPlaceholderStaysAndAMissingValueIsEmpty() {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("tps", null);
        values.put("world", "lobby");

        assertThat(AutomationService.fill("{nope} [{tps}] {world}{world}", values))
                .isEqualTo("{nope} [] lobbylobby");
    }

    @Test
    void textWithoutPlaceholdersAndBracesThatDoNotPairAreKept() {
        Map<String, String> values = Map.of("a", "$1\\b");

        assertThat(AutomationService.fill("x { y } {a", values)).isEqualTo("x { y } {a");
        assertThat(AutomationService.fill("{a}", values)).isEqualTo("$1\\b");
    }
}
