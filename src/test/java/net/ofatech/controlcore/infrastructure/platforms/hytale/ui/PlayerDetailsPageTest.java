package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.Test;

class PlayerDetailsPageTest {

    private final PlayerDetailsPage page = new PlayerDetailsPage(Look.SLATE, TestTexts.english());

    @Test
    void choosingCustomStartsAtTheGamesValuesAndSavesNothingYet() {
        page.open(profile("a", DeathRule.KEEP));

        page.choose("custom");
        assertThat(page.rule()).isEqualTo(DeathRule.custom(50, 10));
        assertThat(page.unsaved()).isTrue();
    }

    @Test
    void choosingCustomAgainKeepsTheSavedPercentages() {
        page.open(profile("a", DeathRule.custom(20, 30)));

        page.choose("drop");
        page.choose("custom");
        assertThat(page.rule()).isEqualTo(DeathRule.custom(20, 30));
        assertThat(page.unsaved()).isFalse();

        page.slide(PlayerDetailsPage.ITEMS, 60.0);
        page.choose("custom");
        assertThat(page.rule()).isEqualTo(DeathRule.custom(60, 30));
    }

    @Test
    void everyChoiceWaitsForSave() {
        page.open(profile("a", DeathRule.KEEP));
        assertThat(page.unsaved()).isFalse();

        page.choose("drop");
        assertThat(page.rule()).isEqualTo(DeathRule.DROP);
        assertThat(page.unsaved()).isTrue();
        page.choose("junk");
        assertThat(page.rule()).isEqualTo(DeathRule.DROP);

        page.choose("keep");
        assertThat(page.unsaved()).isFalse();
    }

    @Test
    void slidersChangeOnePercentageAndStayInRange() {
        page.open(profile("a", DeathRule.custom(20, 30)));

        page.slide(PlayerDetailsPage.ITEMS, 74.6);
        page.slide(PlayerDetailsPage.WEAR, 900.0);
        page.slide(PlayerDetailsPage.WEAR, null);
        page.slide(PlayerDetailsPage.WEAR, Double.NaN);

        assertThat(page.rule()).isEqualTo(DeathRule.custom(75, 100));
    }

    @Test
    void aChoiceMadeWhileSavingStaysUnsaved() {
        page.open(profile("a", DeathRule.DEFAULT));
        page.choose("keep");
        page.choose("drop");

        page.saved(DeathRule.KEEP);
        page.open(profile("a", DeathRule.KEEP));
        assertThat(page.rule()).isEqualTo(DeathRule.DROP);
        assertThat(page.unsaved()).isTrue();

        page.saved(DeathRule.DROP);
        page.open(profile("a", DeathRule.DROP));
        assertThat(page.unsaved()).isFalse();
    }

    @Test
    void anUnsavedRuleSurvivesARefreshButNotAnotherPlayer() {
        page.open(profile("a", DeathRule.DEFAULT));
        page.choose("custom");
        page.slide(PlayerDetailsPage.ITEMS, 5.0);

        page.open(profile("a", DeathRule.DEFAULT));
        assertThat(page.rule()).isEqualTo(DeathRule.custom(5, 10));

        page.open(profile("b", DeathRule.DEFAULT));
        assertThat(page.rule()).isEqualTo(DeathRule.DEFAULT);
    }

    private static PlayersView.Profile profile(String id, DeathRule rule) {
        PlayersView.Entry entry =
                new PlayersView.Entry(id, "Player " + id, true, false, false, false, false, false, "", "");
        return new PlayersView.Profile(entry, List.of(), rule, "", true, true, List.of(), List.of());
    }
}
