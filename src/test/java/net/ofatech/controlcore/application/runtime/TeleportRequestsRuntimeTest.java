package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.TeleportRequestsApi;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.event.TeleportRequestAccepted;
import net.ofatech.controlcore.domain.event.TeleportRequestEnded;
import net.ofatech.controlcore.domain.event.TeleportRequestMade;
import net.ofatech.controlcore.domain.model.PlayerInfo;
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
        var guard = api().guard("events", (traveller, other, world, x, y, z) -> false);
        ask(alice, "Bob");
        accept(bob);
        guard.close();
        api().guard("broken", (traveller, other, world, x, y, z) -> {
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
        api().guard("late", (traveller, other, world, x, y, z) -> {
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

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(
                player.id(), List.of("admin", "settings", "announcements", "backups", "bans", "players", "restart"));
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
