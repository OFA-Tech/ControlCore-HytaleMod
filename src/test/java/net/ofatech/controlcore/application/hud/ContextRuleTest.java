package net.ofatech.controlcore.application.hud;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.hud.HudPart;
import net.ofatech.controlcore.domain.ports.game.PlayerContext.Context;
import org.junit.jupiter.api.Test;

class ContextRuleTest {

    @Test
    void aLineNamesAPartAHideOrShowAndOneCondition() {
        assertThat(ContextRule.parse("compass hide combat"))
                .contains(new ContextRule(HudPart.COMPASS, false, "combat"));
        assertThat(ContextRule.parse("  CHAT  Show  world:Lobby "))
                .contains(new ContextRule(HudPart.CHAT, true, "world:lobby"));
        assertThat(ContextRule.parse("compass hide mode:creative"))
                .contains(new ContextRule(HudPart.COMPASS, false, "mode:creative"));
        assertThat(ContextRule.parse("compass show no-combat"))
                .contains(new ContextRule(HudPart.COMPASS, true, "no-combat"));
    }

    @Test
    void aLineThatIsNotUnderstoodIsIgnored() {
        for (String line : new String[] {
            null,
            "",
            "compass",
            "compass hide",
            "compass hide combat now",
            "compass remove combat",
            "compass hide fighting",
            "compass hide world:",
            "compass hide mode:",
            "nothing hide combat"
        }) {
            assertThat(ContextRule.parse(line)).as(String.valueOf(line)).isEqualTo(Optional.empty());
        }
    }

    @Test
    void theConditionsLookAtCombatWorldAndGameMode() {
        Context fighting = new Context("Lobby", "Creative", true);
        Context calm = new Context("default", "Adventure", false);

        assertThat(matches("compass hide combat", fighting)).isTrue();
        assertThat(matches("compass hide combat", calm)).isFalse();
        assertThat(matches("compass hide no-combat", fighting)).isFalse();
        assertThat(matches("compass hide no-combat", calm)).isTrue();
        assertThat(matches("compass hide world:lobby", fighting)).isTrue();
        assertThat(matches("compass hide world:lobby", calm)).isFalse();
        assertThat(matches("compass hide mode:creative", fighting)).isTrue();
        assertThat(matches("compass hide mode:creative", calm)).isFalse();
    }

    private static boolean matches(String line, Context context) {
        return ContextRule.parse(line).orElseThrow().matches(context);
    }
}
