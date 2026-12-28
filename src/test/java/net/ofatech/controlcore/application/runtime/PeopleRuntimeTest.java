package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.HubButtonPressed;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubElement.Field;
import net.ofatech.controlcore.domain.model.hub.HubView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The People page: write to somebody and ignore them. */
class PeopleRuntimeTest extends RuntimeTestBase {

    private static final String PAGE = "controlcore:people";

    private PlayerInfo alice;
    private PlayerInfo bob;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        platform.players.join("Admin");
        alice = normal("Alice");
        bob = normal("Bob");
    }

    @Test
    void teleportRequestsAreAskedAnsweredAndTakenBackWithButtons() {
        var requests = ControlCoreApi.get().teleportRequests();
        HubView hub = open(alice);
        click(alice, hub, bob.id().toString(), null);

        click(alice, hub, "goto:" + bob.id(), null);
        assertThat(requests.open(alice.id())).singleElement().matches(r -> !r.here());
        click(alice, open(alice), "tp-cancel", null);
        assertThat(requests.open(alice.id())).isEmpty();

        requests.ask(bob.id(), alice.id(), true);
        click(alice, open(alice), "deny:" + bob.id(), null);
        assertThat(requests.open(alice.id())).isEmpty();

        platform.clock.now = platform.clock.now.plusSeconds(31);
        HubView again = open(bob);
        click(bob, again, alice.id().toString(), null);
        click(bob, again, "bring:" + alice.id(), null);
        assertThat(requests.open(bob.id())).singleElement().matches(r -> r.here());
        click(alice, open(alice), "accept:" + bob.id(), null);
        assertThat(requests.open(bob.id())).singleElement().matches(r -> r.accepted());
    }

    @Test
    void everyOtherPlayerOnlineHasACard() {
        HubView hub = open(alice);

        assertThat(cards(hub)).containsExactly("Admin", "Bob");
    }

    @Test
    void aPlayerTheGameHidesHasNoCard() {
        platform.players.hidden.put(alice.id(), bob.id());

        assertThat(cards(open(alice))).containsExactly("Admin");
    }

    @Test
    void aMessageToAPlayerTheGameHidesAnswersAsIfTheyWereNotOnline() {
        platform.players.hidden.put(alice.id(), bob.id());

        var sent = ControlCoreApi.get().messages().send(alice.id(), bob.id(), "hello");

        assertThat(sent.error().code()).isEqualTo("Messages.NotOnline");
        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
    }

    @Test
    void aPlayerMayAnswerAHiddenPlayerWhoWroteToThem() {
        platform.players.hidden.put(alice.id(), bob.id());
        ControlCoreApi.get().messages().send(bob.id(), alice.id(), "hello");

        assertThat(ControlCoreApi.get()
                        .messages()
                        .send(alice.id(), bob.id(), "hi")
                        .isSuccess())
                .isTrue();
    }

    @Test
    void aTeleportRequestToAPlayerTheGameHidesAnswersAsIfTheyWereNotOnline() {
        platform.players.hidden.put(alice.id(), bob.id());

        var asked = ControlCoreApi.get().teleportRequests().ask(alice.id(), bob.id(), false);

        assertThat(asked.error().code()).isEqualTo("Teleport.NotOnline");
        assertThat(ControlCoreApi.get().teleportRequests().open(bob.id())).isEmpty();
    }

    @Test
    void aMessageIsWrittenFromThePageWithoutTheLogNote() {
        HubView hub = open(alice);
        click(alice, hub, bob.id().toString(), null);

        HubView.View after = click(alice, hub, "message:" + bob.id(), "'tis [here]");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("From Alice: 'tis [here]");
        assertThat(after.notice()).contains("To Bob: 'tis [here]").doesNotContain("log");
    }

    @Test
    void ignoringAndTakingBackAreButtons() {
        HubView hub = open(bob);

        click(bob, hub, alice.id().toString(), null);
        click(bob, hub, "ignore:" + alice.id(), null);
        assertThat(ControlCoreApi.get().messages().ignored(bob.id())).containsExactly(alice.id());

        click(bob, hub, "unignore:" + alice.id(), null);
        assertThat(ControlCoreApi.get().messages().ignored(bob.id())).isEmpty();
    }

    @Test
    void ignoringTakingBackAndTheTeleportAnswersSayWhatTheCommandsSay() {
        var requests = ControlCoreApi.get().teleportRequests();
        HubView hub = open(bob);
        click(bob, hub, alice.id().toString(), null);

        assertThat(click(bob, hub, "ignore:" + alice.id(), null).notice()).isEqualTo("You now ignore Alice.");
        assertThat(click(bob, hub, "unignore:" + alice.id(), null).notice()).isEqualTo("You no longer ignore Alice.");

        requests.ask(alice.id(), bob.id(), true);
        assertThat(click(bob, open(bob), "deny:" + alice.id(), null).notice()).isEqualTo("You said no to Alice.");

        platform.clock.now = platform.clock.now.plusSeconds(31);
        requests.ask(bob.id(), alice.id(), false);
        assertThat(click(bob, open(bob), "tp-cancel", null).notice()).isEqualTo("Your teleport request is taken back.");

        platform.clock.now = platform.clock.now.plusSeconds(31);
        requests.ask(alice.id(), bob.id(), false);
        assertThat(click(bob, open(bob), "accept:" + alice.id(), null).notice())
                .isEqualTo("Accepting the request from Alice.");

        ControlCoreApi.get().messages().ignore(bob.id(), alice.id());
        assertThat(click(bob, open(bob), "forget:" + alice.id(), null).notice())
                .isEqualTo("You no longer ignore Alice.");
    }

    @Test
    void aReplyFieldNamesWhoWroteLastAndAnswersThem() {
        assertThat(replyLabel(open(alice))).isEmpty();
        platform.commands.run("cc-msg", bob, Map.of("player", "Alice", "text", "hi"));
        HubView hub = open(alice);

        assertThat(replyLabel(hub)).contains("Reply to Bob");
        HubView.View after = click(alice, hub, "reply", "back at you");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("From Alice: back at you");
        assertThat(after.notice()).contains("To Bob: back at you");
        assertThat(click(alice, hub, "reply", "  ").notice()).isEmpty();
    }

    @Test
    void aReplyIsRefusedLikeTheCommandWhenTheWriterIsGone() {
        platform.commands.run("cc-msg", bob, Map.of("player", "Alice", "text", "hi"));
        HubView hub = open(alice);
        platform.players.leave(bob);

        assertThat(click(alice, hub, "reply", "wait").notice()).contains("not online");
    }

    @Test
    void anOfflinePlayerIsIgnoredAndTakenBackByName() {
        PlayerId carol = PlayerId.of(UUID.randomUUID());
        platform.playerData.put(carol, "session.name", "Carol");
        HubView hub = open(alice);

        assertThat(click(alice, hub, "ignore-name", "Carol").notice()).isEqualTo("You now ignore Carol.");
        assertThat(ControlCoreApi.get().messages().ignored(alice.id())).containsExactly(carol);
        assertThat(click(alice, hub, "forget:" + carol, null).notice()).isEqualTo("You no longer ignore Carol.");
        assertThat(click(alice, hub, "ignore-name", "Nobody Known").notice())
                .isEqualTo("No player by that name is known.");
        assertThat(click(alice, hub, "ignore-name", "Alice").notice()).isEqualTo("That is you.");
        assertThat(ControlCoreApi.get().messages().ignored(alice.id())).isEmpty();
    }

    @Test
    void aRefusalIsSaidOnThePage() {
        platform.commands.run("cc-mute", platform.players.join("Admin"), Map.of("player", "Alice", "length", "1h"));
        HubView hub = open(alice);
        click(alice, hub, bob.id().toString(), null);

        assertThat(click(alice, hub, "message:" + bob.id(), "hi").notice()).contains("muted");
    }

    @Test
    void theIgnoredListBelowTakesThemBackToo() {
        ControlCoreApi.get().messages().ignore(bob.id(), alice.id());
        HubView hub = open(bob);

        click(bob, hub, "forget:" + alice.id(), null);

        assertThat(ControlCoreApi.get().messages().ignored(bob.id())).isEmpty();
    }

    @Test
    void noModHearsWhichButtonsOfThisPageWerePressed() {
        var heard = new ArrayList<HubButtonPressed>();
        ControlCoreApi.get().events().subscribe(HubButtonPressed.class, heard::add);
        HubView hub = open(bob);
        click(bob, hub, alice.id().toString(), null);

        click(bob, hub, "message:" + alice.id(), "hi");
        click(bob, hub, "goto:" + alice.id(), null);
        click(bob, hub, "tp-cancel", null);
        click(bob, hub, "ignore:" + alice.id(), null);
        click(bob, hub, "forget:" + alice.id(), null);

        assertThat(heard).isEmpty();
    }

    @Test
    void aTextSentFromThePageIsInNoLogHistoryEntryEventOrError() {
        var events = new ArrayList<DomainEvent>();
        ControlCoreApi.get().events().subscribe(DomainEvent.class, events::add);
        HubView hub = open(alice);
        click(alice, hub, bob.id().toString(), null);

        click(alice, hub, "message:" + bob.id(), "secretword");
        platform.commands.run("cc-mute", platform.players.join("Admin"), Map.of("player", "Alice", "length", "1h"));
        String refusal = click(alice, hub, "message:" + bob.id(), "secretword").notice();

        assertThat(platform.log.contains("secretword")).isFalse();
        assertThat(ControlCoreApi.get()
                        .history()
                        .list(Optional.empty(), "", 100)
                        .toString())
                .doesNotContain("secretword");
        assertThat(events.toString()).doesNotContain("secretword");
        assertThat(refusal).doesNotContain("secretword");
    }

    @Test
    void aSearchLongerThanTheFieldIsRefusedByTheServer() {
        HubView hub = open(alice);

        assertThat(click(alice, hub, "search", "x".repeat(41)).notice()).isNotEmpty();
        assertThat(cards(hub)).contains("Bob");
    }

    @Test
    void theReportActionIsHiddenForYourselfAndAdmins() {
        PlayerInfo admin = platform.players.join("Admin");
        HubView hub = open(alice);
        var grid = hub.current().elements().stream()
                .filter(CardGrid.class::isInstance)
                .map(CardGrid.class::cast)
                .findFirst()
                .orElseThrow();
        for (PlayerInfo target : List.of(alice, admin)) {
            assertThat(grid.details().getOrDefault(target.id().toString(), List.of()))
                    .noneMatch(row -> row.id().startsWith("report"));
        }
    }

    @Test
    void selectingAReasonThenPressingReportSubmitsTheTypedText() {
        HubView hub = open(alice);
        click(alice, hub, bob.id().toString(), null);
        click(alice, hub, "report-reason:" + bob.id(), "cheating");
        var view = click(alice, hub, "report-text:" + bob.id(), "used an aimbot");
        assertThat(view.notice()).contains("Bob");
        assertThat(platform.moderation.data.reports()).singleElement().satisfies(report -> {
            assertThat(report.reporter()).isEqualTo(alice.id());
            assertThat(report.reported()).isEqualTo(bob.id());
            assertThat(report.reason()).isEqualTo("cheating");
            assertThat(report.text()).isEqualTo("used an aimbot");
        });
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(
                player.id(),
                List.of(
                        "admin",
                        "settings",
                        "announcements",
                        "backups",
                        "bans",
                        "players",
                        "restart",
                        "maintenance",
                        "history",
                        "history.rollback",
                        "snapshots"));
        return player;
    }

    private HubView open(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of("page", PAGE)).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    private static Optional<String> replyLabel(HubView hub) {
        return hub.current().elements().stream()
                .filter(Field.class::isInstance)
                .map(Field.class::cast)
                .filter(field -> field.id().equals("reply"))
                .map(field -> field.label().fallbackText())
                .findFirst();
    }

    private static List<String> cards(HubView hub) {
        return hub.current().elements().stream()
                .filter(CardGrid.class::isInstance)
                .flatMap(grid -> ((CardGrid) grid).cards().stream())
                .map(card -> card.title().fallback())
                .toList();
    }

    /** The panel wraps every click like this, and History takes the name from it. */
    private static HubView.View click(PlayerInfo player, HubView hub, String elementId, String value) {
        HubView.View now = hub.current();
        HubView.View[] after = new HubView.View[1];
        ChangeContext.fromPanel(
                player.id(),
                player.name(),
                () -> after[0] = hub.click(now.pageId(), now.cardId(), elementId, Optional.ofNullable(value))
                        .orElseThrow());
        return after[0];
    }
}
