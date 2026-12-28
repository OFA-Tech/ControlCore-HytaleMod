package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubWaitingApi;
import net.ofatech.controlcore.domain.event.WaitingAnswered;
import net.ofatech.controlcore.domain.event.WaitingPosted;
import net.ofatech.controlcore.domain.event.WaitingRanOut;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubWaitingRuntimeTest extends RuntimeTestBase {

    private static final String INVITE = "vampires:invite";
    private static final String MOD = "Someone:Vampires";

    private final List<WaitingAnswered> answered = new ArrayList<>();
    private final List<WaitingPosted> posted = new ArrayList<>();
    private final List<WaitingRanOut> ranOut = new ArrayList<>();
    private PlayerInfo ana;
    private PlayerInfo ben;
    private HubWaitingApi waiting;

    @BeforeEach
    void start() {
        platform.modCatalog.add(MOD, false);
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
        ben = platform.players.join("Ben");
        waiting = ControlCoreApi.get().hub().waiting();
        ControlCoreApi.get().events().subscribe(WaitingAnswered.class, answered::add);
        ControlCoreApi.get().events().subscribe(WaitingPosted.class, posted::add);
        ControlCoreApi.get().events().subscribe(WaitingRanOut.class, ranOut::add);
    }

    @Test
    void anItemIsKeptWithItsTextsUntilItIsAnsweredOnce() {
        assertThat(waiting.post(ana.id(), invite()).isSuccess()).isTrue();

        assertThat(waiting.of(ana.id())).containsExactly(invite());
        assertThat(posted).containsExactly(new WaitingPosted(ana.id(), INVITE));

        assertThat(waiting.answer(ana.id(), INVITE, "yes").isSuccess()).isTrue();
        assertThat(waiting.of(ana.id())).isEmpty();
        assertThat(waiting.answer(ana.id(), INVITE, "yes").error().code()).isEqualTo("Hub.UnknownItem");
        assertThat(answered).containsExactly(new WaitingAnswered(ana.id(), INVITE, "yes"));
    }

    @Test
    void anAnswerThatWasNotOfferedIsRefusedAndTheItemStays() {
        waiting.post(ana.id(), invite());

        assertThat(waiting.answer(ana.id(), INVITE, "maybe").error().code()).isEqualTo("Hub.UnknownAnswer");

        assertThat(waiting.of(ana.id())).hasSize(1);
        assertThat(answered).isEmpty();
    }

    @Test
    void aPlayerCannotAnswerSomebodyElsesItem() {
        waiting.post(ana.id(), invite());

        assertThat(waiting.answer(ben.id(), INVITE, "yes").error().code()).isEqualTo("Hub.UnknownItem");
        assertThat(waiting.of(ana.id())).hasSize(1);
    }

    @Test
    void anItemRunsOutByTheClockAndSaysSoOnce() {
        waiting.post(ana.id(), invite().until(platform.clock.now.plus(Duration.ofMinutes(5))));

        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(5));

        assertThat(waiting.of(ana.id())).isEmpty();
        assertThat(waiting.of(ana.id())).isEmpty();
        assertThat(waiting.answer(ana.id(), INVITE, "yes").error().code()).isEqualTo("Hub.UnknownItem");
        assertThat(ranOut).containsExactly(new WaitingRanOut(ana.id(), INVITE));
    }

    @Test
    void updatingChangesOnlyAnItemThatIsThereAndWithdrawingTakesItAway() {
        assertThat(waiting.update(ana.id(), invite()).error().code()).isEqualTo("Hub.UnknownItem");
        waiting.post(ana.id(), invite());
        WaitingItem changed = invite().withAnswer("later", Text.of("Later"));

        assertThat(waiting.update(ana.id(), changed).isSuccess()).isTrue();
        assertThat(waiting.of(ana.id())).containsExactly(changed);

        waiting.withdraw(ana.id(), INVITE);
        assertThat(waiting.of(ana.id())).isEmpty();
        assertThat(answered).isEmpty();
    }

    @Test
    void nothingIsPostedOverASaveThatIsProtected() {
        platform.playerData.put(ana.id(), "mod:controlcore:waiting", "{\"saveVersion\":9,\"data\":{}}");

        assertThat(waiting.post(ana.id(), invite()).error().code()).isEqualTo("Saves.Protected");
        assertThat(posted).isEmpty();
    }

    @Test
    void anAnswerForAModThatIsNotRunningIsRefusedAndTheItemStays() {
        waiting.post(ana.id(), invite());
        platform.modCatalog.mods.clear();

        assertThat(waiting.answer(ana.id(), INVITE, "yes").error().code()).isEqualTo("Hub.ModMissing");

        assertThat(waiting.of(ana.id())).hasSize(1);
        assertThat(answered).isEmpty();
    }

    @Test
    void modsHearThatAnItemRanOutWithoutAnybodyLooking() {
        waiting.post(ana.id(), invite().until(platform.clock.now.plus(Duration.ofMinutes(5))));
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(6));

        platform.scheduler.runAll();

        assertThat(ranOut).hasSize(1);
    }

    @Test
    void theCommandsListAndAnswerOnlyThePlayersOwnItems() {
        waiting.post(ana.id(), invite());

        assertThat(list(ana)).contains(INVITE, "Vlad asks you to join.", "yes", "Join");
        assertThat(list(ben)).doesNotContain(INVITE);
        Map<String, Object> yes = Map.of("item", INVITE, "answer", "yes");
        assertThat(platform.commands.run("cc-waiting-answer", ben, yes).error().code())
                .isEqualTo("Hub.UnknownItem");
        assertThat(platform.commands.run("cc-waiting-answer", ana, yes).isSuccess())
                .isTrue();
        assertThat(answered).hasSize(1);
    }

    @Test
    void aDamagedItemHidesNothingElseAndIsKeptWithTheNextWrite() {
        waiting.post(ana.id(), invite());
        String good = saved(ana).replaceFirst("^.*?\"data\": ?\\[", "").replaceFirst("]}$", "");
        String noAnswers = "{\"id\":\"wolves:a\",\"modId\":\"Someone:Wolves\",\"answers\":null}";
        String badId = good.replace(INVITE, "no mod in front");
        String badDate = good.replace(INVITE, "wolves:b").replaceFirst("}$", ",\"until\":\"tomorrow\"}");
        put(ana, "[" + String.join(",", noAnswers, badId, good, badDate, "7") + "]");

        assertThat(waiting.of(ana.id())).containsExactly(invite());
        assertThat(open(ana).waiting()).isEqualTo(1);
        assertThat(waiting.answer(ana.id(), INVITE, "yes").isSuccess()).isTrue();

        assertThat(waiting.of(ana.id())).isEmpty();
        assertThat(saved(ana)).contains(noAnswers, "no mod in front", "tomorrow", "7");
    }

    @Test
    void aSaveThatIsNoListIsKeptToo() {
        put(ana, "{\"old\":true}");

        assertThat(waiting.of(ana.id())).isEmpty();
        assertThat(waiting.post(ana.id(), invite()).isSuccess()).isTrue();

        assertThat(waiting.of(ana.id())).containsExactly(invite());
        assertThat(saved(ana)).contains("{\"old\":true}");
    }

    @Test
    void aDamagedItemIsLoggedOnceAndTheTaskReachesTheNextPlayers() {
        put(ana, "[{}]");
        waiting.post(ben.id(), invite().until(platform.clock.now.plus(Duration.ofMinutes(5))));
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(6));

        platform.scheduler.runAll();
        waiting.of(ana.id());

        assertThat(ranOut).containsExactly(new WaitingRanOut(ben.id(), INVITE));
        assertThat(platform.log.lines)
                .filteredOn(line ->
                        line.contains("waiting item") && line.contains(ana.id().toString()))
                .hasSize(1);
    }

    @Test
    void anAnswerToAnItemThatChangedSinceItWasDrawnIsRefused() {
        waiting.post(ana.id(), invite());
        HubView hub = open(ana);
        String drawn = firstAnswer(hub);
        WaitingItem other = WaitingItem.of(INVITE, MOD, Text.of("Duel"), Text.of("Fight Vlad?"))
                .withAnswer("yes", Text.of("Fight"));
        waiting.post(ana.id(), other);

        HubView.View next =
                hub.click("controlcore:home", "", drawn, Optional.empty()).orElseThrow();

        assertThat(answered).isEmpty();
        assertThat(next.notice()).isEqualTo("That is no longer available.");
        assertThat(waiting.of(ana.id())).containsExactly(other);
        hub.click("controlcore:home", "", firstAnswer(hub), Optional.empty());
        assertThat(answered).hasSize(1);
    }

    @Test
    void theSenderIsSavedWithTheItemAndShownUnderIt() {
        WaitingItem item = invite().from(ben);
        waiting.post(ana.id(), item);

        assertThat(waiting.of(ana.id())).containsExactly(item);
        assertThat(people(open(ana))).containsExactly(ben);
        assertThat(list(ana)).contains("Ben sent you this");
    }

    @Test
    void theHubFollowsTheSettingForPlayerHeads() {
        HubView hub = open(ana);
        assertThat(hub.showsHeads()).isTrue();

        ControlCoreApi.get().settings().write(SettingId.of("controlcore:player-heads"), Optional.empty(), "false");

        assertThat(hub.showsHeads()).isFalse();
    }

    @Test
    void anItemSavedBeforeThereWereSendersStillLoads() {
        waiting.post(ana.id(), invite());

        assertThat(saved(ana)).doesNotContain("from");
        assertThat(waiting.of(ana.id())).containsExactly(invite());
        assertThat(people(open(ana))).isEmpty();
    }

    @Test
    void homeSaysHowMuchTimeIsLeft() {
        assertThat(timeLeft(Duration.ofHours(52))).isEqualTo("2 d 4 h left");
        assertThat(timeLeft(Duration.ofMinutes(125))).isEqualTo("2 h 5 min left");
        assertThat(timeLeft(Duration.ofSeconds(119))).isEqualTo("1 min left");
        assertThat(timeLeft(Duration.ofSeconds(59))).isEqualTo("Less than a minute left");
        assertThat(list(ana)).contains("Less than a minute left");

        waiting.post(ana.id(), invite());
        assertThat(card(open(ana)).state().fallbackText()).isEmpty();
    }

    @Test
    void onlyAnOpenHomeGetsTheNewTimes() {
        waiting.post(ana.id(), invite().until(platform.clock.now.plus(Duration.ofMinutes(5))));
        platform.scheduler.runAll();
        assertThat(platform.controlPanel.timesShown).isEmpty();

        HubView hub = open(ana);
        platform.scheduler.runAll();
        assertThat(platform.controlPanel.timesShown).containsOnly(ana.id());
        assertThat(hub.timesLeft()).containsOnlyKeys(card(hub).id());

        platform.controlPanel.timesShown.clear();
        platform.controlPanel.choose(ana.id(), ControlPanelTab.PLAYER_PREFS);
        platform.scheduler.runAll();
        assertThat(platform.controlPanel.timesShown).isEmpty();
    }

    private String timeLeft(Duration left) {
        waiting.post(ana.id(), invite().until(platform.clock.now.plus(left)));
        return englishOf(card(open(ana)).state());
    }

    private String englishOf(Text text) {
        return platform.controlPanel.lastContent.translator().translate(text);
    }

    private static HubElement.Card card(HubView hub) {
        return hub.current().elements().stream()
                .filter(HubElement.Card.class::isInstance)
                .map(HubElement.Card.class::cast)
                .filter(card -> card.id().startsWith("waiting:"))
                .findFirst()
                .orElseThrow();
    }

    private static List<PlayerInfo> people(HubView hub) {
        return hub.current().elements().stream()
                .filter(HubElement.Person.class::isInstance)
                // Home's own You and People places are not senders.
                .filter(person -> !person.id().equals("you") && !person.id().startsWith("person:"))
                .map(person -> ((HubElement.Person) person).player())
                .toList();
    }

    private HubView open(PlayerInfo player) {
        platform.commands.run("cc-hub", player, Map.of());
        return platform.controlPanel.lastContent.hub();
    }

    private static String firstAnswer(HubView hub) {
        return hub.current().elements().stream()
                .filter(HubElement.Buttons.class::isInstance)
                .map(row -> ((HubElement.Buttons) row).buttons().getFirst().id())
                .filter(id -> id.startsWith("waiting:"))
                .findFirst()
                .orElseThrow();
    }

    private String saved(PlayerInfo player) {
        return platform.playerData.get(player.id(), "mod:controlcore:waiting").orElseThrow();
    }

    private void put(PlayerInfo player, String items) {
        platform.playerData.put(
                player.id(), "mod:controlcore:waiting", "{\"saveVersion\": 1, \"data\": " + items + "}");
    }

    private String list(PlayerInfo player) {
        return platform.commands
                .run("cc-waiting", player, Map.of())
                .value()
                .text()
                .orElseThrow();
    }

    @Test
    void aWaitWithAStartAndAnEndShowsABarOfTheTimeLeft() {
        waiting.post(ana.id(), invite().until(platform.clock.now.plusSeconds(60)));
        assertThat(open(ana).current().elements()).noneMatch(HubElement.Progress.class::isInstance);

        waiting.post(
                ana.id(),
                invite().since(platform.clock.now.minusSeconds(20)).until(platform.clock.now.plusSeconds(60)));

        assertThat(open(ana).current().elements())
                .filteredOn(HubElement.Progress.class::isInstance)
                .singleElement()
                .satisfies(element ->
                        assertThat(((HubElement.Progress) element).fraction()).isEqualTo(0.75));
    }

    @Test
    void theStartTimeOfAWaitIsKept() {
        WaitingItem item = invite().since(platform.clock.now).until(platform.clock.now.plusSeconds(60));

        waiting.post(ana.id(), item);

        assertThat(waiting.of(ana.id())).containsExactly(item);
    }

    private static WaitingItem invite() {
        return WaitingItem.of(
                        INVITE,
                        MOD,
                        Text.key("vampires.invite.title", "Clan invite"),
                        Text.key("vampires.invite.body", "{name} asks you to join.")
                                .with("name", "Vlad"))
                .withAnswer("yes", Text.of("Join"))
                .withAnswer("no", Text.of("Refuse"));
    }
}
