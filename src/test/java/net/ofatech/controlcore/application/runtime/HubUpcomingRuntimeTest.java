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
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.Tracked;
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
    void aBoxMadeByTheButtonEndsWhenItsEntryIsWithdrawn() {
        upcoming.post(moon(Duration.ofMinutes(90)));
        track(ana, "Full moon");
        tick();
        assertThat(box(ana)).isPresent();

        upcoming.withdraw(MOON);
        tick();

        assertThat(box(ana)).isEmpty();
        assertThat(ControlCoreApi.get().hub().tracking().of(ana.id())).isEmpty();
    }

    @Test
    void aBoxMadeByTheButtonEndsWhenTheRestartIsCancelled() {
        platform.commands.runAsConsole("cc-restart", Map.of("in", "10m"));
        track(ana, "Restart");
        tick();
        assertThat(box(ana)).map(TrackedBox::countdown).contains("10:00");

        platform.commands.runAsConsole("cc-restart-cancel", Map.of());
        tick();

        assertThat(box(ana)).isEmpty();
        assertThat(ControlCoreApi.get().hub().tracking().of(ana.id())).isEmpty();
    }

    @Test
    void aBoxMadeByTheButtonEndsWhenMaintenanceIsSwitchedOffEarly() {
        platform.commands.runAsConsole("cc-maintenance", Map.of("state", "on", "for", "30m"));
        track(ana, "Maintenance mode ends");
        tick();
        assertThat(box(ana)).map(TrackedBox::countdown).contains("30:00");

        platform.commands.runAsConsole("cc-maintenance", Map.of("state", "off"));
        tick();

        assertThat(box(ana)).isEmpty();
        assertThat(ControlCoreApi.get().hub().tracking().of(ana.id())).isEmpty();
    }

    @Test
    void aBoxMadeByTheButtonEndsWhenItsTimePasses() {
        upcoming.post(moon(Duration.ofMinutes(90)));
        track(ana, "Full moon");
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(90).minusSeconds(1));
        tick();
        assertThat(box(ana)).map(TrackedBox::countdown).contains("0:01");

        platform.clock.now = platform.clock.now.plusSeconds(1);
        tick();

        assertThat(box(ana)).isEmpty();
        assertThat(ControlCoreApi.get().hub().tracking().of(ana.id())).isEmpty();
    }

    @Test
    void aBoxMadeByTheButtonFollowsAnEntryPostedAgainWithANewTimeOrTitle() {
        upcoming.post(moon(Duration.ofMinutes(90)));
        track(ana, "Full moon");
        tick();
        assertThat(box(ana)).map(TrackedBox::countdown).contains("1:30:00");

        upcoming.post(entry(MOON, "Full moon", Duration.ofMinutes(45)));
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Full moon");
        assertThat(box(ana)).map(TrackedBox::countdown).contains("45:00");

        upcoming.post(entry(MOON, "Blood moon", Duration.ofMinutes(45)));
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Blood moon");
        assertThat(box(ana)).map(TrackedBox::line).contains("Coming up");
        assertThat(ControlCoreApi.get().hub().tracking().of(ana.id())).contains(MOON);
    }

    @Test
    void aBoxMadeByTheButtonShowsItsTitleInThePlayersOwnLanguage() {
        platform.commands.runAsConsole("cc-restart", Map.of("in", "10m"));
        track(ana, "Restart");
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Restart");

        platform.players.languages.put(ana.id(), "pt-BR");
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Reinício");
        assertThat(box(ana)).map(TrackedBox::line).contains("Em breve");

        platform.players.languages.put(ana.id(), "es-ES");
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Reinicio");
    }

    @Test
    void aBoxAModMadeItselfIsNeverTouchedEvenWithTheSameIdAsAnEntry() {
        ControlCoreApi.get()
                .hub()
                .tracking()
                .track(
                        ana.id(),
                        Tracked.of(MOON, Text.of("Mod box"), Text.of("Mod line"))
                                .until(platform.clock.now.plus(Duration.ofHours(1))));
        upcoming.post(moon(Duration.ofMinutes(5)));
        tick();
        TrackedBox before = box(ana).orElseThrow();
        assertThat(before.title()).isEqualTo("Mod box");

        upcoming.post(entry(MOON, "Blood moon", Duration.ofMinutes(9)));
        tick();
        assertThat(box(ana)).contains(before);
        upcoming.withdraw(MOON);
        tick();
        assertThat(box(ana)).contains(before);
        upcoming.post(moon(Duration.ofMinutes(2)));
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(3));
        tick();

        assertThat(box(ana)).map(TrackedBox::title).contains("Mod box");
        assertThat(ControlCoreApi.get().hub().tracking().of(ana.id())).contains(MOON);
    }

    @Test
    void aModThatTracksAfterTheButtonTakesTheBoxOver() {
        upcoming.post(moon(Duration.ofMinutes(90)));
        track(ana, "Full moon");

        ControlCoreApi.get()
                .hub()
                .tracking()
                .track(ana.id(), Tracked.of(MOON, Text.of("Mod box"), Text.of("Mod line")));
        upcoming.withdraw(MOON);
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Mod box");

        upcoming.post(moon(Duration.ofMinutes(10)));
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(20));
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Mod box");
    }

    @Test
    void aModThatUpdatesAfterTheButtonTakesTheBoxOver() {
        upcoming.post(moon(Duration.ofMinutes(90)));
        track(ana, "Full moon");

        ControlCoreApi.get()
                .hub()
                .tracking()
                .update(ana.id(), MOON, Tracked.of(MOON, Text.of("Mod box"), Text.of("Mod line")));
        upcoming.post(entry(MOON, "Blood moon", Duration.ofMinutes(10)));
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Mod box");
        upcoming.withdraw(MOON);
        tick();

        assertThat(box(ana)).map(TrackedBox::title).contains("Mod box");
        ControlCoreApi.get().hub().tracking().end(ana.id(), MOON);
        tick();
        assertThat(box(ana)).isEmpty();
    }

    @Test
    void aModThatUpdatesAnotherIdAfterTheButtonLeavesTheBoxFollowing() {
        upcoming.post(moon(Duration.ofMinutes(90)));
        track(ana, "Full moon");

        ControlCoreApi.get()
                .hub()
                .tracking()
                .update(ana.id(), "other:ore", Tracked.of("other:ore", Text.of("Ore"), Text.of("Dig")));
        upcoming.withdraw(MOON);
        tick();

        assertThat(box(ana)).isEmpty();
    }

    @Test
    void aPlayersOwnEntryWinsAndTheBoxFollowsWhatThatPlayerNowSees() {
        upcoming.post(moon(Duration.ofHours(2)));
        track(ana, "Full moon");
        track(ben, "Full moon");
        tick();
        assertThat(box(ana)).map(TrackedBox::countdown).contains("2:00:00");

        upcoming.post(ana.id(), entry(MOON, "Own moon", Duration.ofMinutes(10)));
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Own moon");
        assertThat(box(ana)).map(TrackedBox::countdown).contains("10:00");
        assertThat(box(ben)).map(TrackedBox::title).contains("Full moon");
        assertThat(box(ben)).map(TrackedBox::countdown).contains("2:00:00");

        upcoming.withdraw(MOON);
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Own moon");
        assertThat(box(ben)).isEmpty();

        upcoming.post(entry(MOON, "Full moon", Duration.ofHours(3)));
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Own moon");
        assertThat(box(ben)).isEmpty();

        upcoming.withdraw(ana.id(), MOON);
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Full moon");
        assertThat(box(ana)).map(TrackedBox::countdown).contains("3:00:00");

        upcoming.withdraw(MOON);
        tick();
        assertThat(box(ana)).isEmpty();
    }

    @Test
    void aBoxMadeByTheButtonSurvivesLeavingAndJoiningAndKeepsFollowingWhileAway() {
        upcoming.post(moon(Duration.ofMinutes(90)));
        track(ana, "Full moon");
        tick();
        platform.connectedPublisher.publish(new PlayerLeft(ana));
        platform.players.leave(ana);
        platform.overlay.tracked.clear();
        upcoming.post(entry(MOON, "Blood moon", Duration.ofMinutes(30)));
        tick();
        assertThat(ControlCoreApi.get().hub().tracking().of(ana.id())).contains(MOON);

        ana = platform.players.join("Ana");
        platform.connectedPublisher.publish(new PlayerJoined(ana));
        tick();

        assertThat(box(ana)).map(TrackedBox::title).contains("Blood moon");
        assertThat(box(ana)).map(TrackedBox::countdown).contains("30:00");

        platform.connectedPublisher.publish(new PlayerLeft(ana));
        platform.players.leave(ana);
        upcoming.withdraw(MOON);
        tick();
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

    private void track(PlayerInfo player, String title) {
        HubView hub = home(player);
        HubElement.CardGrid grid = upcomingIn(hub).orElseThrow();
        press(hub, grid.cards().getFirst().id());
        press(hub, trackButton(grid, title).id());
    }

    private Optional<TrackedBox> box(PlayerInfo player) {
        return platform.overlay.tracked.getOrDefault(player.id(), Optional.empty());
    }

    private void tick() {
        platform.scheduler.entries.stream()
                .filter(entry -> !entry.cancelled && Duration.ofSeconds(1).equals(entry.period))
                .forEach(entry -> entry.work.run());
    }
}
