package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubUpcomingApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.Upcoming;
import net.ofatech.controlcore.domain.model.hud.TrackedBox;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubUpcomingRuntimeTest extends RuntimeTestBase {

    private static final String MOON = "mymod:full-moon";

    private PlayerInfo ana;
    private PlayerInfo ben;
    private HubUpcomingApi upcoming;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
        ben = platform.players.join("Ben");
        platform.connectedPublisher.publish(new PlayerJoined(ana));
        platform.connectedPublisher.publish(new PlayerJoined(ben));
        upcoming = ControlCoreApi.get().hub().upcoming();
    }

    @Test
    void entriesComeSoonestFirstAndPostingTheSameIdReplacesIt() {
        assertThat(upcoming.post(moon(Duration.ofHours(5))).isSuccess()).isTrue();
        assertThat(upcoming.post(entry("mymod:raid", "Raid", Duration.ofMinutes(20)))
                        .isSuccess())
                .isTrue();
        assertThat(upcoming.of(ana.id())).extracting(Upcoming::id).containsExactly("mymod:raid", MOON);

        upcoming.post(moon(Duration.ofMinutes(5)));

        assertThat(upcoming.of(ana.id())).extracting(Upcoming::id).containsExactly(MOON, "mymod:raid");
    }

    @Test
    void anEntryGoesAwayWhenItsTimeHasPassedAndOnePassedAlreadyIsRefused() {
        upcoming.post(moon(Duration.ofMinutes(5)));
        assertThat(upcoming.post(entry("mymod:late", "Late", Duration.ZERO))
                        .error()
                        .code())
                .isEqualTo("Upcoming.Past");

        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(5));

        assertThat(upcoming.of(ana.id())).isEmpty();
    }

    @Test
    void anEntryForOnePlayerIsSeenOnlyByThatPlayerAndWithdrawTakesItAway() {
        upcoming.post(moon(Duration.ofHours(1)));
        upcoming.post(ana.id(), entry("mymod:smelter", "Smelter ready", Duration.ofMinutes(3)));

        assertThat(upcoming.of(ana.id())).extracting(Upcoming::id).containsExactly("mymod:smelter", MOON);
        assertThat(upcoming.of(ben.id())).extracting(Upcoming::id).containsExactly(MOON);

        upcoming.withdraw(ben.id(), "mymod:smelter");
        assertThat(upcoming.of(ana.id())).hasSize(2);
        upcoming.withdraw(ana.id(), "mymod:smelter");
        upcoming.withdraw(MOON);
        assertThat(upcoming.of(ana.id())).isEmpty();
    }

    @Test
    void aModHasFiftyEntriesForEveryoneAndFiftyForEachPlayer() {
        for (int i = 0; i < HubUpcomingApi.LIMIT; i++) {
            assertThat(upcoming.post(entry("mymod:e" + i, "E", Duration.ofHours(1)))
                            .isSuccess())
                    .isTrue();
            assertThat(upcoming.post(ana.id(), entry("mymod:p" + i, "P", Duration.ofHours(1)))
                            .isSuccess())
                    .isTrue();
        }

        assertThat(upcoming.post(entry("mymod:one-more", "E", Duration.ofHours(1)))
                        .error()
                        .code())
                .isEqualTo("Upcoming.TooMany");
        assertThat(upcoming.post(ana.id(), entry("mymod:one-more", "P", Duration.ofHours(1)))
                        .error()
                        .code())
                .isEqualTo("Upcoming.TooMany");
        assertThat(upcoming.post(entry("mymod:e0", "Replaced", Duration.ofHours(2)))
                        .isSuccess())
                .isTrue();
        assertThat(upcoming.post(ben.id(), entry("mymod:one-more", "P", Duration.ofHours(1)))
                        .isSuccess())
                .isTrue();
        assertThat(upcoming.post(entry("other:one", "Other", Duration.ofHours(1)))
                        .isSuccess())
                .isTrue();
    }

    @Test
    void theRestartCountdownAndTheEndOfMaintenanceAreThere() {
        assertThat(upcoming.of(ana.id())).isEmpty();

        platform.commands.runAsConsole("cc-restart", Map.of("in", "10m"));
        platform.commands.runAsConsole("cc-maintenance", Map.of("state", "on", "for", "30m"));

        assertThat(upcoming.of(ana.id()))
                .extracting(entry -> entry.title().fallbackText())
                .containsExactly("Restart", "Maintenance mode ends");
        assertThat(upcoming.of(ana.id()).getFirst().at()).isEqualTo(platform.clock.now.plus(Duration.ofMinutes(10)));

        platform.commands.runAsConsole("cc-restart-cancel", Map.of());
        assertThat(upcoming.of(ana.id()))
                .extracting(entry -> entry.title().fallbackText())
                .containsExactly("Maintenance mode ends");
        platform.commands.runAsConsole("cc-maintenance", Map.of("state", "off"));
        assertThat(upcoming.of(ana.id())).isEmpty();
    }

    @Test
    void homeShowsTheNextThreeWithTheirTimeAndNothingWhenThereIsNothing() {
        assertThat(upcomingGrid(ana)).isEmpty();

        upcoming.post(entry("mymod:a", "Alpha", Duration.ofMinutes(12)));
        upcoming.post(entry("mymod:b", "Bravo", Duration.ofHours(2)));
        upcoming.post(entry("mymod:c", "Charlie", Duration.ofDays(2).plusHours(3)));
        upcoming.post(entry("mymod:d", "Delta", Duration.ofSeconds(30)));

        HubElement.CardGrid grid = upcomingGrid(ana).orElseThrow();
        assertThat(grid.cards()).hasSize(1);
        assertThat(grid.cards().getFirst().body().fallbackText())
                .isEqualTo("Delta in less than a minute\nAlpha in 12 min\nBravo in 2 h 0 min");
        assertThat(grid.details().get(grid.cards().getFirst().id()))
                .filteredOn(HubElement.Card.class::isInstance)
                .extracting(element -> ((HubElement.Card) element).title().fallbackText())
                .containsExactly("Delta", "Alpha", "Bravo", "Charlie");

        assertThat(upcomingGrid(ben)).isPresent();
        upcoming.withdraw("mymod:a");
        upcoming.withdraw("mymod:b");
        upcoming.withdraw("mymod:c");
        upcoming.withdraw("mymod:d");
        assertThat(upcomingGrid(ana)).isEmpty();
    }

    @Test
    void theTrackButtonOnARowShowsABoxCountingDownToItsTime() {
        upcoming.post(entry("mymod:smelter", "Smelter ready", Duration.ofMinutes(90)));
        HubView hub = home(ana);
        HubElement.CardGrid grid = upcomingIn(hub).orElseThrow();
        press(hub, grid.cards().getFirst().id());
        String button = trackButton(grid, "Smelter ready").id();

        assertThat(press(hub, button).notice()).isEqualTo("Tracking it on your screen.");

        assertThat(ControlCoreApi.get().hub().tracking().of(ana.id())).contains("mymod:smelter");
        tick();
        assertThat(platform.overlay.tracked.get(ana.id()))
                .get()
                .extracting(TrackedBox::title, TrackedBox::countdown)
                .containsExactly("Smelter ready", "1:30:00");
        assertThat(hub.current().elements())
                .filteredOn(HubElement.Card.class::isInstance)
                .map(HubElement.Card.class::cast)
                .singleElement()
                .satisfies(row ->
                        assertThat(row.button().orElseThrow().unavailable()).isPresent());
        assertThat(platform.overlay.tracked.getOrDefault(ben.id(), Optional.empty()))
                .isEmpty();
    }

    @Test
    void aTrackPressOnAnEntryThatIsGoneTracksNothing() {
        upcoming.post(entry("mymod:smelter", "Smelter ready", Duration.ofMinutes(90)));
        HubView hub = home(ana);
        HubElement.CardGrid grid = upcomingIn(hub).orElseThrow();
        press(hub, grid.cards().getFirst().id());
        String button = trackButton(grid, "Smelter ready").id();

        upcoming.withdraw("mymod:smelter");

        assertThat(press(hub, button).notice()).isEqualTo("That is no longer available.");
        assertThat(ControlCoreApi.get().hub().tracking().of(ana.id())).isEmpty();
    }

    @Test
    void theCommandListsWhatIsComingUpForThePlayer() {
        assertThat(platform.commands
                        .run("cc-upcoming", ana, Map.of())
                        .value()
                        .text()
                        .orElseThrow())
                .isEqualTo("Nothing is coming up.");

        upcoming.post(entry("mymod:a", "Alpha", Duration.ofMinutes(12)));
        upcoming.post(ana.id(), entry("mymod:b", "Bravo", Duration.ofHours(2)));

        assertThat(platform.commands
                        .run("cc-upcoming", ana, Map.of())
                        .value()
                        .text()
                        .orElseThrow())
                .isEqualTo("- Alpha in 12 min\n- Bravo in 2 h 0 min");
        assertThat(platform.commands
                        .run("cc-upcoming", ben, Map.of())
                        .value()
                        .text()
                        .orElseThrow())
                .isEqualTo("- Alpha in 12 min");
    }

    @Test
    void aTitleIsCutAfterSixtyCharactersWhereItIsShown() {
        upcoming.post(entry("mymod:long", "x".repeat(80), Duration.ofMinutes(12)));

        assertThat(platform.commands
                        .run("cc-upcoming", ana, Map.of())
                        .value()
                        .text()
                        .orElseThrow())
                .isEqualTo("- " + "x".repeat(59) + "\u2026 in 12 min");
    }

    @Test
    void aHiddenModNameIsNotInAnythingAPlayerReads() {
        platform.commands.run("cc-set", ana, Map.of("id", "controlcore:mods-hidden", "value", "Acme:Moons"));
        platform.deniedNodesFor.put(ben.id(), List.of("settings", "admin"));
        upcoming.post(entry("acme:moons", "Full moon", Duration.ofMinutes(12)));
        upcoming.post(ben.id(), entry("acme:dusk", "Dusk", Duration.ofMinutes(20)));

        HubView hub = home(ben);
        String reply = platform.commands
                .run("cc-upcoming", ben, Map.of())
                .value()
                .text()
                .orElseThrow();
        HubElement.CardGrid grid = upcomingIn(hub).orElseThrow();
        press(hub, grid.cards().getFirst().id());

        assertThat(reply).isEqualTo("- Full moon in 12 min\n- Dusk in 20 min");
        List<String> shown = new java.util.ArrayList<>();
        grid.cards()
                .forEach(card -> shown.addAll(List.of(
                        card.title().fallbackText(),
                        card.body().fallbackText(),
                        card.corner().fallbackText())));
        hub.current().elements().stream()
                .map(HubElement.Card.class::cast)
                .forEach(card -> shown.addAll(List.of(
                        card.title().fallbackText(),
                        card.body().fallbackText(),
                        card.corner().fallbackText())));
        assertThat(String.join("\n", shown) + "\n" + reply)
                .doesNotContainIgnoringCase("acme")
                .doesNotContainIgnoringCase("moons");
    }

    private Upcoming moon(Duration in) {
        return entry(MOON, "Full moon", in);
    }

    private Upcoming entry(String id, String title, Duration in) {
        Instant at = platform.clock.now.plus(in);
        return Upcoming.of(id, Text.of(title), at);
    }

    private Optional<HubElement.CardGrid> upcomingGrid(PlayerInfo player) {
        return upcomingIn(home(player));
    }

    private static Optional<HubElement.CardGrid> upcomingIn(HubView hub) {
        return hub.current().elements().stream()
                .filter(element -> element.id().equals("upcoming"))
                .map(HubElement.CardGrid.class::cast)
                .findFirst();
    }

    private static HubView.View press(HubView hub, String elementId) {
        HubView.View now = hub.current();
        return hub.click(now.pageId(), now.cardId(), elementId, Optional.empty())
                .orElseThrow();
    }

    private static net.ofatech.controlcore.domain.model.hub.HubButton trackButton(
            HubElement.CardGrid grid, String title) {
        List<HubElement> rows = grid.details().get(grid.cards().getFirst().id());
        return rows.stream()
                .filter(HubElement.Card.class::isInstance)
                .map(HubElement.Card.class::cast)
                .filter(card -> card.title().fallbackText().equals(title))
                .findFirst()
                .orElseThrow()
                .button()
                .orElseThrow();
    }

    private HubView home(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of()).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    private void tick() {
        platform.scheduler.entries.stream()
                .filter(entry -> !entry.cancelled && Duration.ofSeconds(1).equals(entry.period))
                .forEach(entry -> entry.work.run());
    }
}
