package net.ofatech.controlcore.domain.model.players;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class DeathRuleTest {

    @Test
    void everyRuleSurvivesBeingSavedAndRead() {
        for (DeathRule rule : List.of(DeathRule.DEFAULT, DeathRule.KEEP, DeathRule.DROP, DeathRule.custom(50, 10))) {
            assertThat(DeathRule.parse(rule.encode())).contains(rule);
        }
        assertThat(DeathRule.custom(50, 10).encode()).isEqualTo("custom:50:10");
        assertThat(DeathRule.KEEP.encode()).isEqualTo("keep");
    }

    @Test
    void textThatIsNotARuleIsRefused() {
        for (String text : List.of(
                "",
                "junk",
                "custom",
                "custom:50",
                "custom:101:0",
                "custom:-1:0",
                "custom:x:1",
                "custom:1:2:3",
                "keep:1:2")) {
            assertThat(DeathRule.parse(text)).as(text).isEmpty();
        }
        assertThat(DeathRule.parse(null)).isEmpty();
    }

    @Test
    void percentagesOutsideZeroToHundredAreRefused() {
        assertThatThrownBy(() -> DeathRule.custom(101, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DeathRule.custom(0, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
