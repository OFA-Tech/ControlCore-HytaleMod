package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.fakes.RecordingLog;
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

    /** Somebody who holds only players.kick, say, sees the list and that button, not the buttons that need more. */
    static class PlayersTabReachTest {

        private static PlayersView view(boolean inspect) {
            PlayersView.Entry other =
                    new PlayersView.Entry("id-1", "Builder", true, false, false, false, false, false, "", "");
            return (PlayersView) Proxy.newProxyInstance(
                    PlayersView.class.getClassLoader(), new Class<?>[] {PlayersView.class}, (proxy, method, args) -> {
                        if (method.getReturnType() == PlayersView.Rights.class) {
                            return new PlayersView.Rights(
                                    true, false, false, false, false, false, false, false, false, inspect, false,
                                    false);
                        }
                        if (method.getName().equals("list")) {
                            return List.of(other);
                        }
                        if (method.getName().equals("live") || method.getName().equals("resolve")) {
                            return CompletableFuture.completedFuture(Optional.empty());
                        }
                        if (method.getReturnType() == boolean.class) {
                            return false;
                        }
                        if (method.getName().equals("viewer")) {
                            return "me";
                        }
                        return method.getReturnType() == List.class ? List.of() : null;
                    });
        }

        private static List<String> shown(boolean inspect, String selector) {
            PlayersTab tab = new PlayersTab(
                    Look.SLATE, view(inspect), null, Optional.empty(), TestTexts.english(), host(), new RecordingLog());
            UICommandBuilder commands = new UICommandBuilder();
            tab.build(commands, new UIEventBuilder());
            return Arrays.stream(commands.getCommands())
                    .filter(command -> selector.equals(command.selector))
                    .map(command -> String.valueOf(command.data))
                    .toList();
        }

        @Test
        void theDetailsAndChatButtonsAreOnlyThereForWhoMayLookIntoPlayers() {
            assertThat(shown(false, "#PlayerChat.Visible"))
                    .singleElement()
                    .asString()
                    .contains("false");
            assertThat(shown(false, "#PlayersRows[0] #Details.Visible"))
                    .singleElement()
                    .asString()
                    .contains("false");
            assertThat(shown(true, "#PlayerChat.Visible"))
                    .singleElement()
                    .asString()
                    .contains("true");
            assertThat(shown(true, "#PlayersRows[0] #Details.Visible"))
                    .singleElement()
                    .asString()
                    .contains("true");
            assertThat(shown(false, "#PlayersRows[0] #Kick.Visible"))
                    .singleElement()
                    .asString()
                    .contains("true");
        }

        private static PlayersTab.Host host() {
            return new PlayersTab.Host() {
                @Override
                public void rebuild() {}

                @Override
                public void send(UICommandBuilder update) {}

                @Override
                public void later(Runnable work) {}

                @Override
                public PlayerRef viewer() {
                    return null;
                }

                @Override
                public void resize(String element, int pixels, UICommandBuilder update) {}
            };
        }
    }
}
