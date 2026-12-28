package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubHomeApi;
import net.ofatech.controlcore.api.ServerApi;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.event.WaitingAnswered;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.system.RecentProblems;
import net.ofatech.controlcore.fakes.FakeServerBackups;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HubHomeRuntimeTest extends RuntimeTestBase {

    private static final String HOME = "controlcore:home";
    private static final String BLOOD = "vampires:blood";
    private static final String INVITE = "vampires:invite";
    private static final String MOD = "Someone:Vampires";
    private static final Text TEXT = Text.of("Blood");
    private static final List<String> ALL_NODES = net.ofatech.controlcore.fakes.FakePlatform.andActionNodes(List.of(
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

    private final List<HubClick> clicks = new ArrayList<>();
    private PlayerInfo admin;
    private PlayerInfo guest;
    private HubHomeApi home;

    @BeforeEach
    void start() {
        platform.modCatalog.add(MOD, false);
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(guest.id(), ALL_NODES);
        home = ControlCoreApi.get().hub().home();
    }

    @Test
    void theHubOpensOnHomeForEveryPlayer() {
        HubView hub = open(guest);

        assertThat(platform.controlPanel.lastTab).isEqualTo(ControlPanelTab.HOME);
        assertThat(hub.current().pageId()).isEqualTo(HOME);
        assertThat(hub.current().canGoBack()).isFalse();
        assertThat(hub.hasExtras(HOME)).isFalse();
    }

    @Test
    void adminsSeeTheFiveCardsAndPlayersWithoutRightsNone() {
        assertThat(cardIds(open(admin)))
                .containsExactly(
                        "controlcore:players-online",
                        "controlcore:last-backup",
                        "controlcore:server-health",
                        "controlcore:pending-restarts",
                        "controlcore:maintenance-mode");
        assertThat(cardIds(open(guest))).isEmpty();
        assertThat(open(guest).current().elements()).last().isInstanceOf(HubElement.Empty.class);
    }

    @Test
    void aHelperOnlySeesTheCardOfTheRightTheyHave() {
        platform.deniedNodesFor.put(guest.id(), without("backups"));
        assertThat(cardIds(open(guest))).containsExactly("controlcore:last-backup");

        platform.deniedNodesFor.put(guest.id(), without("restart"));
        assertThat(cardIds(open(guest))).containsExactly("controlcore:pending-restarts");
    }

    @Test
    void theAdminCardsAreGoneWhileThePanelIsSwitchedOff() {
        platform.commands.run("cc-set", admin, Map.of("id", "controlcore:control-panel-enabled", "value", "false"));

        assertThat(cardIds(open(admin))).isEmpty();
    }

    @Test
    void healthAndBackupsAreReadOnceForAFewSecondsForAllAdmins(@TempDir Path folder) throws IOException {
        platform.backups.directory = Optional.of(folder);
        PlayerInfo second = platform.players.join("Second");
        String health = body(admin, "controlcore:server-health");
        String backup = body(admin, "controlcore:last-backup");

        platform.problems.add(new RecentProblems.Problem(platform.clock.now, true, "boom"));
        FakeServerBackups.zip(folder.resolve("2026-01-01_10-00-00.zip"), "a", "b");
        platform.clock.now = platform.clock.now.plusSeconds(4);

        assertThat(body(second, "controlcore:server-health")).isEqualTo(health);
        assertThat(body(second, "controlcore:last-backup")).isEqualTo(backup);
        platform.deniedNodesFor.put(second.id(), ALL_NODES);
        assertThat(cardIds(open(second))).isEmpty();

        platform.clock.now = platform.clock.now.plusSeconds(1);
        assertThat(body(admin, "controlcore:server-health")).isNotEqualTo(health);
        assertThat(body(admin, "controlcore:last-backup")).isNotEqualTo(backup);
    }

    @Test
    void theMaintenanceCardSaysWhenTheStateIsNotSavedYet() {
        platform.maintenance.failWrites = true;

        ControlCoreApi.get().server().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);

        assertThat(body(admin, "controlcore:maintenance-mode")).contains("Not saved yet");
    }

    private String body(PlayerInfo player, String cardId) {
        return cards(open(player)).stream()
                .filter(card -> card.id().equals(cardId))
                .findFirst()
                .orElseThrow()
                .body()
                .fallbackText();
    }

    @Test
    void aCardOpensItsPage() {
        HubView hub = open(admin);

        HubView.View next = click(hub, "controlcore:server-health/open");

        assertThat(next.builtIn()).contains(ControlPanelTab.HEALTH);
    }

    @Test
    void aModsCardComesAfterControlCoresAndGetsItsOwnButtonIds() {
        home.register("vampires", 0, blood());
        home.register(
                "wolves",
                0,
                HomeCard.of("wolves:moon", who -> Card.of("any", TEXT, TEXT).withButton(HubButton.of("feed", TEXT))));

        HubView hub = open(guest);

        assertThat(cardIds(hub)).containsExactly(BLOOD, "wolves:moon");
        assertThat(cardIds(open(admin))).hasSize(7).endsWith(BLOOD, "wolves:moon");
        assertThat(click(hub, BLOOD + "/feed").notice()).isEqualTo("Fed");
        assertThat(clicks).containsExactly(HubClick.of(guest.id(), HOME, "feed"));
    }

    @Test
    void aCardThatThePlayerMayNoLongerSeeCannotBeClicked() {
        List<PlayerInfo> allowed = new ArrayList<>(List.of(guest));
        home.register("vampires", 0, blood().onlyFor(who -> !allowed.isEmpty()));
        HubView hub = open(guest);
        assertThat(home.visibleTo(guest.id())).extracting(HomeCard::id).containsExactly(BLOOD);

        allowed.clear();

        assertThat(click(hub, BLOOD + "/feed").notice()).isEqualTo("That is no longer available.");
        assertThat(clicks).isEmpty();
        assertThat(home.visibleTo(guest.id())).isEmpty();
    }

    @Test
    void aCardThatFailsShowsItsOwnErrorAndTheOthersStay() {
        home.register("vampires", 0, blood());
        home.register("wolves", 0, HomeCard.of("wolves:moon", who -> {
            throw new NoSuchMethodError("boom");
        }));
        home.register("tech", 0, HomeCard.of("tech:power", who -> null));

        List<Card> cards = cards(open(guest));

        assertThat(cards).extracting(Card::id).containsExactly("tech:power", BLOOD, "wolves:moon");
        assertThat(cards.get(0).body().key()).contains("controlcore.errors.hub.page_failed");
        assertThat(cards.get(1).title()).isEqualTo(TEXT);
        assertThat(cards.get(2).body().key()).contains("controlcore.errors.hub.page_failed");
    }

    @Test
    void unregisteringTakesTheCardAway() {
        home.register("vampires", 0, blood());
        home.unregister("vampires", BLOOD);

        assertThat(cardIds(open(guest))).isEmpty();
    }

    @Test
    void whatWaitsIsCountedInTheMenuAndAnsweredOnHome() {
        List<WaitingAnswered> answered = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(WaitingAnswered.class, answered::add);
        ControlCoreApi.get()
                .hub()
                .waiting()
                .post(
                        guest.id(),
                        WaitingItem.of(INVITE, MOD, Text.of("Clan invite"), Text.of("Join us"))
                                .withAnswer("yes", Text.of("Join"))
                                .withAnswer("no", Text.of("Refuse")));
        HubView hub = open(guest);
        assertThat(hub.waiting()).isEqualTo(1);
        assertThat(open(admin).waiting()).isZero();
        Buttons answers = hub.current().elements().stream()
                .filter(Buttons.class::isInstance)
                .map(Buttons.class::cast)
                .filter(row -> row.id().startsWith("waiting:"))
                .findFirst()
                .orElseThrow();
        assertThat(answers.buttons())
                .extracting(button -> button.label().fallbackText())
                .containsExactly("Join", "Refuse");

        assertThat(click(hub, answers.buttons().getFirst().id()).notice()).isEqualTo("Your answer was sent.");

        assertThat(answered).containsExactly(new WaitingAnswered(guest.id(), INVITE, "yes"));
        assertThat(hub.waiting()).isZero();
        assertThat(hub.current().elements()).noneMatch(element -> element.id().startsWith("waiting:"));
    }

    @Test
    void aCardWithAPlaceStandsInThatPlaceAboveTheOtherCards() {
        home.register("vampires", 0, blood());
        home.register(
                "wolves",
                0,
                HomeCard.of("wolves:pack", who -> Card.of("any", TEXT, TEXT))
                        .withPlace(HomeCard.Place.PEOPLE)
                        .withOrder(5));
        home.register(
                "elves",
                0,
                HomeCard.of("elves:kin", who -> Card.of("any", TEXT, TEXT)).withPlace(HomeCard.Place.YOU));

        List<CardGrid> grids = open(guest).current().elements().stream()
                .filter(CardGrid.class::isInstance)
                .map(CardGrid.class::cast)
                .toList();

        assertThat(grids).extracting(CardGrid::id).containsExactly("you-cards", "people-cards", "cards");
        assertThat(grids)
                .extracting(grid -> grid.cards().getFirst().id())
                .containsExactly("elves:kin", "wolves:pack", BLOOD);
    }

    @Test
    void aViewKeepsItsPlacesWhenHomeIsReadAgain() {
        Subscription kin = home.register(
                "elves",
                0,
                HomeCard.of("elves:kin", who -> Card.of("any", TEXT, TEXT)).withPlace(HomeCard.Place.YOU));
        HubView hub = open(guest);
        HubView.View first = hub.current();
        kin.close();

        hub.current();

        assertThat(first.placeOf("you-cards")).isEqualTo("You");
    }

    @Test
    void homeShowsYouYourWorldAndThePeopleTheViewerMaySee() {
        platform.tuning.worlds.put(guest.id(), "meadow");
        PlayerInfo vanished = platform.players.join("Vanished");
        platform.players.hidden.put(guest.id(), vanished.id());

        List<HubElement> elements = open(guest).current().elements();

        assertThat(elements)
                .extracting(HubElement::id)
                .startsWith("you-title", "you", "where-title", "where", "people", "person:" + admin.id());
        assertThat(elements)
                .filteredOn(HubElement.Heading.class::isInstance)
                .extracting(element -> ((HubElement.Heading) element).text().fallback())
                .contains("You", "Where you are", "People");
        assertThat(elements)
                .filteredOn(HubElement.Person.class::isInstance)
                .extracting(element -> ((HubElement.Person) element).player().name())
                .containsExactly("Guest", "Admin");
    }

    @Test
    void homeOpensThePeoplePageAndTheWorldPageOnlyWhenTheViewerMayOpenIt() {
        platform.tuning.worlds.put(guest.id(), "meadow");
        HubView hub = open(guest);

        assertThat(hub.current().elements())
                .extracting(HubElement::id)
                .contains("people-open")
                .doesNotContain("where-open");
        assertThat(click(hub, "people-open").pageId()).isEqualTo("controlcore:people");

        platform.commandPermissions.grantSpawn(guest.id());
        hub = open(guest);

        assertThat(click(hub, "where-open").pageId()).isEqualTo("controlcore:world");
    }

    @Test
    void theRestCountedOnHomeAreOnThePeoplePageForAGuest() {
        PlayerInfo vanished = platform.players.join("Vanished");
        platform.players.hidden.put(guest.id(), vanished.id());

        HubView.View people = open(guest).open(HubMenu.id(ControlPanelTab.PEOPLE));

        assertThat(people.elements())
                .filteredOn(CardGrid.class::isInstance)
                .flatExtracting(grid -> ((CardGrid) grid).cards())
                .extracting(card -> card.title().toString())
                .hasSize(1)
                .noneMatch(name -> name.contains("Vanished"));
    }

    @Test
    void onlyFivePeopleAreNamedAndTheRestCounted() {
        for (int i = 0; i < 7; i++) {
            platform.players.join("P" + i);
        }

        List<HubElement> elements = open(guest).current().elements();

        assertThat(elements).filteredOn(HubElement.Person.class::isInstance).hasSize(6);
        assertThat(elements).extracting(HubElement::id).contains("people-more");
    }

    private HomeCard blood() {
        return HomeCard.of(BLOOD, who -> Card.of(BLOOD, TEXT, TEXT).withButton(HubButton.of("feed", TEXT)))
                .onClick(click -> {
                    clicks.add(click);
                    return HubReply.of(Text.of("Fed"));
                });
    }

    private static List<String> without(String node) {
        return ALL_NODES.stream().filter(denied -> !denied.equals(node)).toList();
    }

    private static HubView.View click(HubView hub, String elementId) {
        return hub.click(HOME, "", elementId, Optional.empty()).orElseThrow();
    }

    private static List<Card> cards(HubView hub) {
        return hub.current().elements().stream()
                .filter(element -> element.id().equals("cards"))
                .flatMap(grid -> ((CardGrid) grid).cards().stream())
                .toList();
    }

    private static List<String> cardIds(HubView hub) {
        return cards(hub).stream().map(Card::id).toList();
    }

    private HubView open(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of()).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }
}
