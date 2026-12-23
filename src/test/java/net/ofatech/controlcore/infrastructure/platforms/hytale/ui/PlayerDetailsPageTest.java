package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;
import net.ofatech.controlcore.fakes.TestTexts;
import org.junit.jupiter.api.Test;

class PlayerDetailsPageTest {

    private final PlayerDetailsPage page = new PlayerDetailsPage(TestTexts.english());

    @Test
    void itemsKeepTheirSlotAndGapsStayEmpty() {
        PlayerAdmin.Item sword = new PlayerAdmin.Item("hotbar", 0, "Sword", 1);
        PlayerAdmin.Item bread = new PlayerAdmin.Item("hotbar", 3, "Bread", 12);
        PlayerAdmin.Item outside = new PlayerAdmin.Item("hotbar", 9, "Lost", 1);

        assertThat(PlayerDetailsPage.slots(new PlayerAdmin.Section("hotbar", 5, List.of(bread, sword, outside))))
                .containsExactly(
                        Optional.of(sword), Optional.empty(), Optional.empty(), Optional.of(bread), Optional.empty());
    }

    @Test
    void choosingCustomStartsAtTheGamesValuesAndSavesNothingYet() {
        page.open(profile("a", DeathRule.KEEP));

        assertThat(page.choose("custom")).isEmpty();
        assertThat(page.rule()).isEqualTo(DeathRule.custom(50, 10));
    }

    @Test
    void choosingCustomAgainKeepsTheSavedPercentages() {
        page.open(profile("a", DeathRule.custom(20, 30)));

        assertThat(page.choose("custom")).isEmpty();
        assertThat(page.rule()).isEqualTo(DeathRule.custom(20, 30));

        page.slide(PlayerDetailsPage.ITEMS, 60.0);
        assertThat(page.choose("custom")).isEmpty();
        assertThat(page.rule()).isEqualTo(DeathRule.custom(60, 30));
    }

    @Test
    void otherChoicesAreSavedAtOnceUnlessNothingChanges() {
        page.open(profile("a", DeathRule.KEEP));

        assertThat(page.choose("drop")).contains(DeathRule.DROP);
        assertThat(page.choose("keep")).isEmpty();
        assertThat(page.choose("junk")).isEmpty();
        assertThat(page.rule()).isEqualTo(DeathRule.KEEP);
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
        return new PlayersView.Profile(entry, List.of(), rule, "", true, true, Optional.empty(), List.of(), List.of());
    }
}
