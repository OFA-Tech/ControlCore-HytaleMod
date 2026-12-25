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
}
