package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.TeleportGuard;
import net.ofatech.controlcore.api.TeleportRequestsApi;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.event.TeleportRequestAccepted;
import net.ofatech.controlcore.domain.event.TeleportRequestEnded;
import net.ofatech.controlcore.domain.event.TeleportRequestMade;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin.Spot;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A player asks to go to another, or to bring them, and nobody moves who did not agree. */
class TeleportRequestsRuntimeTest extends RuntimeTestBase {

    private static final Spot FAR = new Spot("default", 100, 64, 100);

    private PlayerInfo admin;
    private PlayerInfo alice;
    private PlayerInfo bob;
    private final List<Object> events = new ArrayList<>();

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        standing(admin, "default", false);
        alice = normal("Alice");
        bob = normal("Bob");
        platform.admin.spots.put(bob.id(), FAR);
        var bus = ControlCoreApi.get().events();
        bus.subscribe(TeleportRequestMade.class, events::add);
        bus.subscribe(TeleportRequestAccepted.class, events::add);
        bus.subscribe(TeleportRequestEnded.class, events::add);
    }

    @Test
    void anAcceptedRequestMovesTheAskerAfterTheWaitToWhereTheOtherIsThen() {
        assertThat(ask(alice, "Bob")).doesNotStartWith("refused");
        assertThat(told(bob)).anyMatch(text -> text.contains("Alice"));

        accept(bob);
        tick(2);
        assertThat(platform.admin.moved).isEmpty();
        Spot later = new Spot("default", 120, 64, 100);
        platform.admin.spots.put(bob.id(), later);
        tick(1);

        assertThat(platform.admin.moved).containsExactly(Map.entry(alice.id(), later));
        assertThat(events)
                .containsExactly(
                        new TeleportRequestMade(alice.id(), bob.id()),
                        new TeleportRequestAccepted(alice.id(), bob.id()),
                        new TeleportRequestEnded(alice.id(), bob.id()));
        assertThat(api().open(alice.id())).isEmpty();
    }

    @Test
    void askingSomebodyHereMovesThem() {
        set("controlcore:teleport-wait", "0");

        run("cc-tpahere", alice, Map.of("player", "Bob"));
        accept(bob);

        assertThat(platform.admin.moved).containsExactly(Map.entry(bob.id(), new Spot("default", 0, 64, 0)));
    }

    @Test
    void aRequestEndsByItselfAndTheNextOneHasToWait() {
        ask(alice, "Bob");
        assertThat(ask(alice, "Admin")).isEqualTo("refused: Teleport.HasOpen");
        assertThat(run("cc-tpa", bob, Map.of("player", "Alice"))).isEqualTo("refused: Teleport.HasOpen");

        tick(61);

        assertThat(api().open(bob.id())).isEmpty();
        assertThat(run("cc-tpaccept", bob, Map.of())).isEqualTo("refused: Teleport.NoRequest");
        ask(alice, "Bob");
        run("cc-tpcancel", alice, Map.of());
        assertThat(ask(alice, "Bob")).isEqualTo("refused: Teleport.TooSoon");
        tick(31);
        assertThat(ask(alice, "Bob")).doesNotStartWith("refused");
    }

    @Test
    void anOpenRequestLastsSixtySecondsNotOneLessAndNotOneMore() {
        ask(alice, "Bob");

        tick(59);
        assertThat(api().open(bob.id())).hasSize(1);
        assertThat(run("cc-tpa", alice, Map.of("player", "Bob"))).isEqualTo("refused: Teleport.HasOpen");

        tick(1);
        assertThat(api().open(bob.id())).isEmpty();
        assertThat(run("cc-tpaccept", bob, Map.of())).isEqualTo("refused: Teleport.NoRequest");
    }

    @Test
    void aSecondRequestIsRefusedOutLoudInEveryDirectionAndTheFirstStaysAsItWas() {
        ask(alice, "Bob");

        assertThat(ask(alice, "Admin")).isEqualTo("refused: Teleport.HasOpen");
        assertThat(run("cc-tpahere", alice, Map.of("player", "Admin"))).isEqualTo("refused: Teleport.HasOpen");
        assertThat(run("cc-tpahere", bob, Map.of("player", "Alice"))).isEqualTo("refused: Teleport.HasOpen");

        assertThat(api().open(alice.id()))
                .containsExactly(new TeleportRequestsApi.Request(alice.id(), bob.id(), false, false));
        assertThat(api().open(admin.id())).isEmpty();
        assertThat(events).containsExactly(new TeleportRequestMade(alice.id(), bob.id()));
    }

    @Test
    void whoeverLeavesEndsTheRequestAndTheOneWhoStaysIsToldWhy() {
        for (PlayerInfo leaves : List.of(alice, bob)) {
            PlayerInfo stays = leaves == alice ? bob : alice;
            ask(alice, "Bob");
            platform.messenger.sent.clear();

            platform.connectedPublisher.publish(new PlayerLeft(leaves));

            assertThat(api().open(stays.id())).isEmpty();
            assertThat(told(stays)).as("%s stays", stays.name()).hasSize(1);
            assertThat(events).last().isEqualTo(new TeleportRequestEnded(alice.id(), bob.id()));
            tick(31);
        }
    }

    @Test
    void anIgnoredSenderCannotTellAndTheOtherSeesNothing() {
        run("cc-ignore", bob, Map.of("player", "Alice"));
        platform.messenger.sent.clear();

        String answer = ask(alice, "Bob");

        assertThat(answer).doesNotStartWith("refused");
        assertThat(told(bob)).isEmpty();
        assertThat(events).isEmpty();
        assertThat(api().open(bob.id())).isEmpty();
        assertThat(api().open(alice.id())).hasSize(1);
        assertThat(run("cc-tpaccept", bob, Map.of("player", "Alice"))).isEqualTo("refused: Teleport.NoRequest");
        assertThat(run("cc-tpdeny", bob, Map.of("player", "Alice"))).isEqualTo("refused: Teleport.NoRequest");
        assertThat(ask(alice, "Admin")).isEqualTo("refused: Teleport.HasOpen");
        tick(61);
        assertThat(api().open(alice.id())).isEmpty();
        assertThat(told(alice)).hasSize(1);
        assertThat(told(bob)).isEmpty();
        assertThat(events).isEmpty();
    }

    private void acceptRequests(PlayerInfo player, boolean on) {
        run("cc-pref", player, Map.of("id", "controlcore:accept-teleport-requests", "value", String.valueOf(on)));
    }

    @Test
    void requestsToAPlayerAreOnByDefault() {
        assertThat(ask(alice, "Bob")).doesNotStartWith("refused");

        assertThat(told(bob)).anyMatch(text -> text.contains("Alice"));
        assertThat(api().open(bob.id())).hasSize(1);
    }

    @Test
    void aPlayerWhoSwitchedRequestsOffIsAskedInSilenceAndTheAskerSeesNoRefusal() {
        acceptRequests(bob, false);
        platform.messenger.sent.clear();

        String answer = ask(alice, "Bob");

        assertThat(answer).doesNotStartWith("refused");
        assertThat(told(bob)).isEmpty();
        assertThat(events).isEmpty();
        assertThat(api().open(bob.id())).isEmpty();
        assertThat(api().open(alice.id())).hasSize(1);
        assertThat(run("cc-tpaccept", bob, Map.of("player", "Alice"))).isEqualTo("refused: Teleport.NoRequest");
        tick(61);
        assertThat(api().open(alice.id())).isEmpty();
        assertThat(told(bob)).isEmpty();
        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void theSwitchIsOnlyAboutRequestsToThePlayerWhoSetItAndCanBeSwitchedBackOn() {
        acceptRequests(bob, false);

        assertThat(ask(bob, "Alice")).doesNotStartWith("refused");
        assertThat(told(alice)).anyMatch(text -> text.contains("Bob"));
        run("cc-tpcancel", bob, Map.of());
        tick(31);

        acceptRequests(bob, true);
        platform.messenger.sent.clear();
        assertThat(ask(alice, "Bob")).doesNotStartWith("refused");
        assertThat(told(bob)).anyMatch(text -> text.contains("Alice"));
        assertThat(api().open(bob.id())).hasSize(1);
    }

    @Test
    void theSwitchOfTheAskerChangesNothingForTheRequestsSheSends() {
        acceptRequests(alice, false);

        assertThat(ask(alice, "Bob")).doesNotStartWith("refused");
        assertThat(told(bob)).anyMatch(text -> text.contains("Alice"));
    }

    @Test
    void aRequestAskedBeforeTheSwitchIsStillAnswerableAndSwitchingOffDoesNotHideIt() {
        ask(alice, "Bob");

        acceptRequests(bob, false);

        assertThat(api().open(bob.id())).hasSize(1);
        assertThat(run("cc-tpdeny", bob, Map.of("player", "Alice"))).doesNotStartWith("refused");
    }

    @Test
    void anAdminsRequestCanBeIgnoredAndTheIgnorerCannotAsk() {
        run("cc-ignore", bob, Map.of("player", "Admin"));
        ask(admin, "Bob");

        assertThat(api().open(bob.id())).isEmpty();
        assertThat(run("cc-tpa", bob, Map.of("player", "Admin"))).isEqualTo("refused: Messages.YouIgnoreThem");
    }

    @Test
    void severalRequestsNeedANameAndOneCanBeDenied() {
        ask(alice, "Bob");
        run("cc-tpa", admin, Map.of("player", "Bob"));

        assertThat(run("cc-tpaccept", bob, Map.of())).contains("Admin", "Alice", "--player=");
        run("cc-tpdeny", bob, Map.of("player", "Alice"));

        assertThat(told(alice)).anyMatch(text -> text.contains("Bob"));
        assertThat(api().open(bob.id()))
                .extracting(TeleportRequestsApi.Request::from)
                .containsExactly(admin.id());
    }

    @Test
    void movingCombatDeathAnotherWorldOrLeavingEndTheWait() {
        Runnable[] trouble = {
            () -> platform.admin.spots.put(alice.id(), new Spot("default", 2, 64, 0)),
            () -> standing(alice, "default", true),
            () -> standing(bob, "default", true),
            () -> platform.admin.dead.add(alice.id()),
            () -> platform.admin.dead.add(bob.id()),
            () -> standing(bob, "other", false),
            () -> platform.connectedPublisher.publish(new PlayerLeft(bob)),
        };
        for (Runnable happens : trouble) {
            ask(alice, "Bob");
            accept(bob);

            happens.run();
            tick(1);

            assertThat(api().open(alice.id())).isEmpty();
            calm();
            platform.admin.dead.clear();
            platform.admin.spots.put(alice.id(), new Spot("default", 0, 64, 0));
            tick(31);
        }
        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void nobodyGoesBetweenWorldsOrAsksWhileFightingOrFrozen() {
        standing(bob, "other", false);
        assertThat(ask(alice, "Bob")).isEqualTo("refused: Teleport.OtherWorld");
        standing(bob, "default", true);
        assertThat(ask(alice, "Bob")).isEqualTo("refused: Teleport.InCombat");
        calm();
        run("cc-freeze", admin, Map.of("player", "Alice"));
        assertThat(ask(alice, "Bob")).isEqualTo("refused: Teleport.Frozen");
        assertThat(run("cc-tpahere", bob, Map.of("player", "Alice"))).isEqualTo("refused: Teleport.Frozen");
    }

    @Test
    void anUnsafeOrUnknownPlaceIsRefusedAndTheRequestStays() {
        set("controlcore:teleport-wait", "0");
        ask(alice, "Bob");

        platform.admin.unsafe.add(bob.id());
        accept(bob);
        platform.admin.unsafe.clear();
        platform.admin.unknown.add(bob.id());
        accept(bob);

        assertThat(platform.admin.moved).isEmpty();
        assertThat(told(bob)).contains("You can't teleport there");
        assertThat(api().open(bob.id())).hasSize(1);
        platform.admin.unknown.clear();
        accept(bob);
        assertThat(platform.admin.moved).hasSize(1);
    }

    @Test
    void theGroundIsCheckedAgainAtTheMove() {
        ask(alice, "Bob");
        accept(bob);

        platform.admin.unsafe.add(bob.id());
        tick(3);

        assertThat(platform.admin.moved).isEmpty();
        assertThat(told(alice)).contains("You can't teleport there");
    }

    @Test
    void aStrangersClaimLetsNobodyInEitherWayButItsOwnersAndAServerClaimDoesNot() {
        set("controlcore:teleport-wait", "0");
        PlayerInfo carol = normal("Carol");
        var claims = ControlCoreApi.get().claims();
        var theirs = claims.create(carol.id(), "Home", ChunkSpot.ofBlock("default", 100, 100))
                .value();

        ask(alice, "Bob");
        accept(bob);
        run("cc-tpahere", bob, Map.of("player", "Admin"));
        run("cc-tpaccept", admin, Map.of());

        assertThat(platform.admin.moved).isEmpty();
        assertThat(told(bob))
                .contains("You can't teleport there")
                .noneMatch(text -> text.contains("Carol") || text.contains("Home"));
        claims.delete(theirs.id());
        claims.createServer("Spawn", ChunkSpot.ofBlock("default", 100, 100));
        accept(bob);
        assertThat(platform.admin.moved).hasSize(1);
    }

    @Test
    void theOtherPlayersOwnClaimIsOpenToThoseTheyAccept() {
        set("controlcore:teleport-wait", "0");
        ControlCoreApi.get().claims().create(bob.id(), "Home", ChunkSpot.ofBlock("default", 100, 100));

        ask(alice, "Bob");
        accept(bob);

        assertThat(platform.admin.moved).hasSize(1);
    }

    @Test
    void aGuardSaysNoAndABrokenGuardCountsAsNo() {
        set("controlcore:teleport-wait", "0");
        var guard = api().guard("events", (traveller, other, from, to) -> false);
        ask(alice, "Bob");
        accept(bob);
        guard.close();
        api().guard("broken", (traveller, other, from, to) -> {
            throw new IllegalStateException("boom");
        });
        accept(bob);

        assertThat(platform.admin.moved).isEmpty();
        assertThat(told(bob)).contains("You can't teleport there");
    }

    @Test
    void theApiDoesTheSameAndActingForAPlayerIsOnlyThatPlayer() {
        set("controlcore:teleport-wait", "0");
        TeleportRequestsApi asAlice = api().actingFor(alice.id());

        assertThat(code(asAlice.ask(bob.id(), alice.id(), false))).isEqualTo("Teleport.NotYours");
        assertThat(asAlice.ask(alice.id(), bob.id(), false).isSuccess()).isTrue();
        assertThat(code(asAlice.accept(bob.id(), alice.id()))).isEqualTo("Teleport.NotYours");
        assertThat(code(asAlice.deny(bob.id(), alice.id()))).isEqualTo("Teleport.NotYours");
        assertThat(code(api().actingFor(bob.id()).cancel(alice.id()))).isEqualTo("Teleport.NotYours");
        assertThat(api().actingFor(admin.id()).open(alice.id())).isEmpty();
        assertThat(api().actingFor(bob.id()).accept(bob.id(), alice.id()).isSuccess())
                .isTrue();
        assertThat(platform.admin.moved).hasSize(1);
    }

    @Test
    void theSettingsTurnItOff() {
        set("controlcore:teleport-closed-worlds", "default");
        assertThat(ask(alice, "Bob")).isEqualTo("refused: Teleport.ClosedWorld");
        set("controlcore:teleport-closed-worlds", "");
        ask(alice, "Bob");
        set("controlcore:teleport-requests", "false");
        tick(1);

        assertThat(api().open(alice.id())).isEmpty();
        assertThat(ask(admin, "Bob")).isEqualTo("refused: Teleport.Off");
    }

    @Test
    void aDeadPlayerCannotBeArrivedBesideAndAnOldRequestCannotBeAnsweredBeforeTheClockTicks() {
        set("controlcore:teleport-wait", "0");
        ask(alice, "Bob");
        platform.admin.dead.add(bob.id());
        accept(bob);
        assertThat(platform.admin.moved).isEmpty();
        assertThat(told(bob)).contains("You can't teleport there");

        platform.admin.dead.clear();
        platform.clock.now = platform.clock.now.plusSeconds(61);
        assertThat(run("cc-tpaccept", bob, Map.of())).isEqualTo("refused: Teleport.NoRequest");
    }

    @Test
    void aFightThatStartsWhileThePlaceIsCheckedAtTheMoveStillStopsIt() {
        set("controlcore:teleport-wait", "0");
        int[] asked = {0};
        api().guard("late", (traveller, other, from, to) -> {
            if (++asked[0] == 2) {
                standing(alice, "default", true);
            }
            return true;
        });
        ask(alice, "Bob");

        accept(bob);

        assertThat(asked[0]).isEqualTo(2);
        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void aCheckThatNeverAnswersEndsByItselfAndALateAnswerMovesNobody() {
        set("controlcore:teleport-wait", "0");
        ask(alice, "Bob");
        platform.admin.stuck.add(bob.id());
        accept(bob);
        assertThat(page(bob)).doesNotContain("accept:");

        tick(11);

        assertThat(api().open(alice.id())).isEmpty();
        answerLate();
        assertThat(platform.admin.moved).isEmpty();
        assertThat(events).doesNotContain(new TeleportRequestAccepted(alice.id(), bob.id()));
    }

    @Test
    void aWaitThatNeverAnswersEndsByItself() {
        ask(alice, "Bob");
        accept(bob);
        platform.admin.stuck.add(bob.id());

        tick(14);

        assertThat(api().open(alice.id())).isEmpty();
        answerLate();
        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void aMoveThatNeverAnswersEndsByItself() {
        set("controlcore:teleport-wait", "0");
        api().guard("slow", (traveller, other, from, to) -> {
            platform.admin.stuck.add(bob.id());
            return true;
        });
        ask(alice, "Bob");
        accept(bob);

        tick(11);

        assertThat(api().open(alice.id())).isEmpty();
        assertThat(events).contains(new TeleportRequestEnded(alice.id(), bob.id()));
        answerLate();
        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void aDeadOrMountedTravellerIsNotMovedEvenWithNoWait() {
        set("controlcore:teleport-wait", "0");
        ask(alice, "Bob");

        platform.admin.dead.add(alice.id());
        accept(bob);
        platform.admin.dead.clear();
        platform.admin.mounted.add(alice.id());
        accept(bob);
        platform.admin.mounted.clear();
        platform.admin.unknown.add(alice.id());
        accept(bob);

        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void aClosingWorldHoldsNobodyElseUp() {
        PlayerInfo carol = normal("Carol");
        PlayerInfo dave = normal("Dave");
        // Each side closes once, so whichever the service looks at first is the closing one in one round.
        for (PlayerInfo closing : List.of(alice, carol)) {
            PlayerInfo fine = closing == alice ? carol : alice;
            ask(alice, "Bob");
            accept(bob);
            ask(carol, "Dave");
            accept(dave);
            platform.contextClosing.add(closing.id());
            platform.admin.moved.clear();

            tick(3);

            assertThat(platform.admin.moved).extracting(Map.Entry::getKey).containsExactly(fine.id());

            tick(61);

            assertThat(platform.contextClosing).contains(closing.id());
            platform.contextClosing.clear();
            assertThat(api().open(closing.id())).isEmpty();
            tick(31);
        }
        assertThat(ask(alice, "Bob")).doesNotStartWith("refused");
    }

    @Test
    void aMoveTheWorldNeverRunsEndsAndMovesNobodyLater() {
        set("controlcore:teleport-wait", "0");
        ask(alice, "Bob");
        platform.admin.holdMoves = true;
        accept(bob);
        platform.messenger.sent.clear();
        events.clear();

        tick(11);

        assertThat(told(alice)).hasSize(1);
        assertThat(events).containsExactly(new TeleportRequestEnded(alice.id(), bob.id()));
        platform.admin.late.forEach(Runnable::run);
        assertThat(platform.admin.moved).isEmpty();
        assertThat(events).hasSize(1);
    }

    @Test
    void aMoveTheWorldRunsAfterTheLimitButBeforeTheNextTickMovesNobody() {
        set("controlcore:teleport-wait", "0");
        ask(alice, "Bob");
        platform.admin.holdMoves = true;
        accept(bob);

        platform.clock.now = platform.clock.now.plusSeconds(10);
        platform.admin.late.forEach(Runnable::run);

        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void theEndIsPublishedAndTheFailureLoggedEvenWhenThePlayerCannotBeTold() {
        set("controlcore:teleport-wait", "0");
        ask(alice, "Bob");
        platform.admin.holdMoves = true;
        accept(bob);
        events.clear();
        platform.messenger.broken = true;

        platform.clock.now = platform.clock.now.plusSeconds(10);
        platform.admin.late.forEach(Runnable::run);

        assertThat(events).containsExactly(new TeleportRequestEnded(alice.id(), bob.id()));
        assertThat(platform.log.contains("Cannot send")).isTrue();
    }

    @Test
    void aMoveTheWorldRefusesIsStillToldAndEnded() {
        set("controlcore:teleport-wait", "0");
        ask(alice, "Bob");
        platform.admin.refusesMoves.add(alice.id());
        platform.messenger.sent.clear();

        accept(bob);

        assertThat(told(alice)).isNotEmpty();
        assertThat(events).contains(new TeleportRequestEnded(alice.id(), bob.id()));
    }

    @Test
    void anErrorFromAGuardCountsAsNo() {
        set("controlcore:teleport-wait", "0");
        api().guard("deep", (traveller, other, from, to) -> {
            throw new StackOverflowError();
        });
        ask(alice, "Bob");
        platform.messenger.sent.clear();

        accept(bob);

        assertThat(platform.admin.moved).isEmpty();
        assertThat(told(bob)).contains("You can't teleport there");
    }

    @Test
    void aSeriousErrorReachesTheLogEveryTimeEvenAfterAnotherFailure() {
        set("controlcore:teleport-wait", "0");
        boolean[] outOfMemory = {false};
        api().guard("events", (traveller, other, from, to) -> {
            if (outOfMemory[0]) {
                throw new OutOfMemoryError("heap");
            }
            throw new IllegalStateException("boom");
        });
        ask(alice, "Bob");
        accept(bob);

        outOfMemory[0] = true;
        accept(bob);
        accept(bob);

        assertThat(platform.log.lines)
                .filteredOn(line -> line.contains("teleport guard") && line.contains("OutOfMemoryError"))
                .hasSize(2);
    }

    @Test
    void ignoringLooksToTheSenderExactlyLikeNotAnswering() {
        for (boolean here : new boolean[] {false, true}) {
            List<String> silent = seen(here, false);
            tick(120);
            List<String> ignored = seen(here, true);
            tick(120);

            assertThat(ignored).isEqualTo(silent);
        }
    }

    /** Everything Alice can see, second by second, after asking Bob. */
    private List<String> seen(boolean here, boolean ignoring) {
        run(ignoring ? "cc-ignore" : "cc-unignore", bob, Map.of("player", "Alice"));
        platform.messenger.sent.clear();
        var seen = new ArrayList<String>();
        seen.add(run(here ? "cc-tpahere" : "cc-tpa", alice, Map.of("player", "Bob")));
        for (int second = 0; second <= 65; second++) {
            var asAlice = api().actingFor(alice.id());
            seen.add(second + " " + asAlice.open(alice.id()) + told(alice) + page(alice));
            seen.add(code(asAlice.ask(alice.id(), bob.id(), here)));
            seen.add(code(asAlice.ask(alice.id(), admin.id(), here)));
            seen.add(code(asAlice.accept(alice.id(), bob.id())));
            if (second == 20) {
                seen.add(run("cc-tpcancel", alice, Map.of()));
                seen.add(run(here ? "cc-tpahere" : "cc-tpa", alice, Map.of("player", "Bob")));
            }
            if (second == 31) {
                seen.add(run(here ? "cc-tpahere" : "cc-tpa", alice, Map.of("player", "Bob")));
            }
            tick(1);
        }
        return seen;
    }

    private String page(PlayerInfo player) {
        assertThat(platform.commands
                        .run("cc-hub", player, Map.of("page", "controlcore:people"))
                        .isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub().current().elements().toString();
    }

    @Test
    void aGuardIsToldWhereTheTravellerSetsOffFrom() {
        set("controlcore:teleport-wait", "0");
        api().guard("jail", (traveller, other, from, to) -> !from.equals(new BlockSpot("default", 0, 64, 0)));
        ask(alice, "Bob");

        accept(bob);

        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void aGuardCannotBeRegisteredInAPlayersName() {
        var asAlice = api().actingFor(alice.id());

        assertThatThrownBy(() -> asAlice.guard("jail", (traveller, other, from, to) -> false))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void aClosedWorldsNameIsMatchedWhateverItsCapitals() {
        set("controlcore:teleport-closed-worlds", "DEFAULT");

        assertThat(ask(alice, "Bob")).isEqualTo("refused: Teleport.ClosedWorld");
    }

    /** A guard with a reason, and a record of what it was asked. */
    private static class Jail implements TeleportGuard {
        final boolean may;
        final Supplier<Optional<String>> reason;
        final List<String> asked = new ArrayList<>();
        final List<Object[]> reasonCalls = new ArrayList<>();

        Jail(boolean may, Supplier<Optional<String>> reason) {
            this.may = may;
            this.reason = reason;
        }

        @Override
        public boolean mayTravel(PlayerId traveller, PlayerId other, BlockSpot from, BlockSpot to) {
            asked.add("mayTravel");
            return may;
        }

        @Override
        public Optional<String> reasonFor(PlayerId traveller, BlockSpot from) {
            reasonCalls.add(new Object[] {traveller, from});
            return reason.get();
        }
    }

    private static Jail jail(String reason) {
        return new Jail(false, () -> Optional.of(reason));
    }

    private static long times(List<String> texts, String part) {
        return texts.stream().filter(text -> text.contains(part)).count();
    }

    @Test
    void theTravellerWhoAskedIsToldTheReasonOnceAndTheOneWhoAnsweredOnlyTheGeneralSentence() {
        set("controlcore:teleport-wait", "0");
        Jail jail = jail("The jail door is shut.");
        api().guard("jail", jail);
        ask(alice, "Bob");
        platform.messenger.sent.clear();

        accept(bob);
        accept(bob);

        assertThat(told(alice)).containsExactly("The jail door is shut.");
        assertThat(told(bob)).doesNotContain("The jail door is shut.").contains("You can't teleport there");
        assertThat(told(bob)).hasSize(2);
        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void whenTheTravellerIsTheOneAnsweringTheReasonTakesThePlaceOfTheGeneralSentence() {
        set("controlcore:teleport-wait", "0");
        api().guard("jail", jail("The jail door is shut."));
        run("cc-tpahere", alice, Map.of("player", "Bob"));
        platform.messenger.sent.clear();

        accept(bob);

        assertThat(told(bob)).containsExactly("The jail door is shut.");
        assertThat(told(alice)).isEmpty();
    }

    @Test
    void theGuardIsAskedOnlyAboutTheTravellerAndWhereTheyStand() {
        set("controlcore:teleport-wait", "0");
        Jail jail = jail("No.");
        api().guard("jail", jail);
        ask(alice, "Bob");

        accept(bob);

        assertThat(jail.reasonCalls).hasSize(1);
        assertThat(jail.reasonCalls.get(0)).containsExactly(alice.id(), new BlockSpot("default", 0, 64, 0));
    }

    @Test
    void aReasonIsOneLineOfAtMost200Characters() {
        set("controlcore:teleport-wait", "0");
        api().guard("jail", new Jail(false, () -> Optional.of("Line one\nline two " + "x".repeat(400))));
        ask(alice, "Bob");
        platform.messenger.sent.clear();

        accept(bob);

        assertThat(told(alice)).hasSize(1);
        assertThat(told(alice).get(0))
                .hasSizeLessThanOrEqualTo(200)
                .doesNotContain("\n")
                .startsWith("Line one line two");
    }

    @Test
    void onlyTheGuardThatSaidNoIsAsked() {
        set("controlcore:teleport-wait", "0");
        Jail first = new Jail(true, () -> Optional.of("never"));
        Jail refusing = jail("The refusing guard.");
        Jail last = jail("Never asked.");
        api().guard("first", first);
        api().guard("refusing", refusing);
        api().guard("last", last);
        ask(alice, "Bob");

        accept(bob);

        assertThat(told(alice)).contains("The refusing guard.").doesNotContain("Never asked.");
        assertThat(first.reasonCalls).isEmpty();
        assertThat(last.asked).as("the guards after it are not asked at all").isEmpty();
        assertThat(last.reasonCalls).isEmpty();
    }

    @Test
    void aGuardWithNoReasonAndAnOldStyleLambdaLeaveTheGeneralSentenceOnly() {
        set("controlcore:teleport-wait", "0");
        api().guard("empty", new Jail(false, Optional::empty));
        ask(alice, "Bob");
        platform.messenger.sent.clear();

        accept(bob);

        assertThat(told(alice)).isEmpty();
        assertThat(told(bob)).containsExactly("You can't teleport there");
    }

    @Test
    void aBlankReasonIsNoReason() {
        set("controlcore:teleport-wait", "0");
        api().guard("blank", new Jail(false, () -> Optional.of("  \n\t ")));
        ask(alice, "Bob");
        platform.messenger.sent.clear();

        accept(bob);

        assertThat(told(alice)).isEmpty();
        assertThat(told(bob)).containsExactly("You can't teleport there");
    }

    @Test
    void aReasonThatThrowsIsContainedAndCountsAsNoReason() {
        set("controlcore:teleport-wait", "0");
        api().guard("broken", new Jail(false, () -> {
            throw new IllegalStateException("boom");
        }));
        ask(alice, "Bob");
        platform.messenger.sent.clear();

        accept(bob);
        accept(bob);

        assertThat(told(alice)).isEmpty();
        assertThat(told(bob)).containsExactly("You can't teleport there", "You can't teleport there");
        assertThat(api().open(alice.id())).hasSize(1);
        assertThat(platform.log.lines)
                .filteredOn(line -> line.contains("failed in reasonFor"))
                .as("said once while it keeps failing")
                .hasSize(1);
    }

    @Test
    void aGuardThatThrowsFromMayTravelIsNotAskedForAReason() {
        set("controlcore:teleport-wait", "0");
        List<Object> asked = new ArrayList<>();
        api().guard("broken", new TeleportGuard() {
            @Override
            public boolean mayTravel(PlayerId traveller, PlayerId other, BlockSpot from, BlockSpot to) {
                throw new IllegalStateException("boom");
            }

            @Override
            public Optional<String> reasonFor(PlayerId traveller, BlockSpot from) {
                asked.add(traveller);
                return Optional.of("A reason from a broken guard.");
            }
        });
        ask(alice, "Bob");
        platform.messenger.sent.clear();

        accept(bob);

        assertThat(asked).isEmpty();
        assertThat(told(alice)).isEmpty();
    }

    @Test
    void aRefusalAtTheMoveFollowsTheGeneralSentenceWithTheReasonOnlyOncePerRequest() {
        int[] checks = {0};
        Jail late = new Jail(false, () -> Optional.of("The door shut while you waited.")) {
            @Override
            public boolean mayTravel(PlayerId traveller, PlayerId other, BlockSpot from, BlockSpot to) {
                return ++checks[0] == 1;
            }
        };
        api().guard("late", late);
        ask(alice, "Bob");
        platform.messenger.sent.clear();

        accept(bob);
        tick(4);

        assertThat(platform.admin.moved).isEmpty();
        assertThat(told(alice))
                .containsSubsequence("You can't teleport there", "The door shut while you waited.")
                .hasSize(3);
        assertThat(times(told(alice), "The door shut while you waited.")).isEqualTo(1);
    }

    @Test
    void aRequestToldAtAnswerTimeIsNotToldAgainAtTheMove() {
        boolean[] open = {false};
        Jail jail = new Jail(false, () -> Optional.of("The door is shut.")) {
            @Override
            public boolean mayTravel(PlayerId traveller, PlayerId other, BlockSpot from, BlockSpot to) {
                return open[0];
            }
        };
        api().guard("jail", jail);
        ask(alice, "Bob");
        platform.messenger.sent.clear();
        accept(bob);
        assertThat(times(told(alice), "The door is shut.")).isEqualTo(1);

        open[0] = true;
        accept(bob);
        open[0] = false;
        tick(4);

        assertThat(platform.admin.moved)
                .as("the door shut again before the move")
                .isEmpty();
        assertThat(told(alice))
                .as("the general sentence follows the move's refusal")
                .endsWith("You can't teleport there");
        assertThat(times(told(alice), "The door is shut.")).isEqualTo(1);
    }

    @Test
    void theReasonIsNotToldWhenAnotherCauseStopsTheMove() {
        set("controlcore:teleport-wait", "0");
        api().guard("open", new Jail(true, () -> Optional.of("Should not be told.")));
        ask(alice, "Bob");
        platform.admin.dead.add(bob.id());
        platform.messenger.sent.clear();

        accept(bob);

        assertThat(told(alice)).isEmpty();
        assertThat(told(bob)).containsExactly("You can't teleport there");
    }

    private void answerLate() {
        platform.admin.stuck.clear();
        List.copyOf(platform.admin.late).forEach(Runnable::run);
        platform.admin.late.clear();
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
        standing(player, "default", false);
        return player;
    }

    private void standing(PlayerInfo player, String world, boolean fighting) {
        platform.context.put(player.id(), new PlayerContext.Context(world, "", fighting));
    }

    private void calm() {
        platform.context
                .keySet()
                .forEach(id -> platform.context.put(id, new PlayerContext.Context("default", "", false)));
    }

    private void tick(int seconds) {
        for (int i = 0; i < seconds; i++) {
            platform.clock.now = platform.clock.now.plusSeconds(1);
            platform.scheduler.runAll();
        }
    }

    private List<String> told(PlayerInfo player) {
        return platform.messenger.textsTo(player.id());
    }

    private String ask(PlayerInfo from, String to) {
        return run("cc-tpa", from, Map.of("player", to));
    }

    private void accept(PlayerInfo player) {
        assertThat(run("cc-tpaccept", player, Map.of())).doesNotStartWith("refused");
    }

    private static TeleportRequestsApi api() {
        return ControlCoreApi.get().teleportRequests();
    }

    private static String code(Result<?> result) {
        return result.isSuccess() ? "ok" : result.error().code();
    }

    private String run(String command, PlayerInfo player, Map<String, Object> args) {
        var result = platform.commands.run(command, player, args);
        return result.fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
    }

    private void set(String id, String value) {
        assertThat(run("cc-set", admin, Map.of("id", id, "value", value))).doesNotStartWith("refused");
    }
}
