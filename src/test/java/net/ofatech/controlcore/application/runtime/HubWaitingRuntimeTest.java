package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubWaitingApi;
import net.ofatech.controlcore.domain.event.WaitingAnswered;
import net.ofatech.controlcore.domain.event.WaitingPosted;
import net.ofatech.controlcore.domain.event.WaitingRanOut;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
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

    private String list(PlayerInfo player) {
        return platform.commands
                .run("cc-waiting", player, Map.of())
                .value()
                .text()
                .orElseThrow();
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
