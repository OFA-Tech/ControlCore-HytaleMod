package net.ofatech.controlcore.domain.model.players;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.controlcore.domain.model.players.DeathRules.Outcome;
import net.ofatech.controlcore.domain.model.players.DeathRules.Source;
import org.junit.jupiter.api.Test;

class DeathRulesTest {

    private static final DeathRule HALF = DeathRule.custom(50, 10);

    @Test
    void thePlayerBeatsTheWorldAndTheWorldBeatsTheServer() {
        assertThat(DeathRules.resolve(DeathRule.KEEP, DeathRule.DROP, HALF, false))
                .isEqualTo(new Outcome(Source.PLAYER, DeathRule.KEEP));
        assertThat(DeathRules.resolve(DeathRule.DEFAULT, DeathRule.DROP, HALF, false))
                .isEqualTo(new Outcome(Source.WORLD, DeathRule.DROP));
        assertThat(DeathRules.resolve(DeathRule.DEFAULT, DeathRule.DEFAULT, HALF, false))
                .isEqualTo(new Outcome(Source.SERVER, HALF));
    }

    @Test
    void withoutAnyRuleTheGameDecides() {
        assertThat(DeathRules.resolve(DeathRule.DEFAULT, DeathRule.DEFAULT, DeathRule.DEFAULT, false))
                .isEqualTo(new Outcome(Source.GAME, DeathRule.DEFAULT));
    }

    @Test
    void aPlaceTheGameProtectsIgnoresOnlyTheServerRule() {
        assertThat(DeathRules.resolve(DeathRule.DEFAULT, DeathRule.DEFAULT, DeathRule.DROP, true))
                .isEqualTo(new Outcome(Source.GAME, DeathRule.DEFAULT));
        assertThat(DeathRules.resolve(DeathRule.DEFAULT, DeathRule.DROP, DeathRule.DEFAULT, true))
                .isEqualTo(new Outcome(Source.WORLD, DeathRule.DROP));
        assertThat(DeathRules.resolve(DeathRule.DROP, DeathRule.DEFAULT, DeathRule.DEFAULT, true))
                .isEqualTo(new Outcome(Source.PLAYER, DeathRule.DROP));
    }

    @Test
    void customWithNoLossStaysACustomRule() {
        DeathRule none = DeathRule.custom(0, 0);
        assertThat(DeathRules.resolve(none, DeathRule.DROP, DeathRule.DROP, false))
                .isEqualTo(new Outcome(Source.PLAYER, none));
    }
}
