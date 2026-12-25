package net.ofatech.controlcore.application.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class SettingsCheckHintTest {

    @Test
    void aHintNeedsOneClosestKeyWithinTwoSlipsAndAQuarterOfTheLength() {
        assertThat(SettingsCheck.closest("wiat", Set.of("wait"))).contains("wait");
        assertThat(SettingsCheck.closest("wat", Set.of("wait"))).isEmpty();
        assertThat(SettingsCheck.closest("teleport-wxyt", Set.of("teleport-wait")))
                .contains("teleport-wait");
        assertThat(SettingsCheck.closest("teleport-xyzt", Set.of("teleport-wait")))
                .isEmpty();
        assertThat(SettingsCheck.closest("limit-c", Set.of("limit-a", "limit-b")))
                .isEmpty();
    }

    @Test
    void aKeyOfAMillionLettersCostsNoTable() {
        java.util.Set<String> candidates = java.util.stream.IntStream.range(0, 200)
                .mapToObj(i -> "teleport-wait-" + i)
                .collect(java.util.stream.Collectors.toSet());

        org.junit.jupiter.api.Assertions.assertTimeout(
                java.time.Duration.ofSeconds(1),
                () -> assertThat(SettingsCheck.closest("a".repeat(1_000_000), candidates))
                        .isEmpty());
    }
}
