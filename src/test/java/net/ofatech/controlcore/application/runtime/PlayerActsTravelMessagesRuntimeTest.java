package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.api.PlayerActsApi;
import net.ofatech.controlcore.api.PlayerGuard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.ports.game.Warps;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Part 3 of "may this player act?": travel (warp, spawn, teleport requests) and private messages. */
class PlayerActsTravelMessagesRuntimeTest extends RuntimeTestBase {

    private static final String MOONS = "acme:moons";
    private static final String STOPPED = "PlayerActs.Stopped";
    private static final String NOT_THERE = "Teleport.NotThere";
    private static final List<String> NOT_ADMIN = List.of(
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
            "snapshots");

    private PlayerInfo admin;
    private PlayerInfo ghost;
    private PlayerInfo bob;
    private PlayerActsApi acts;
    private final Set<PlayerAct> stopped = ConcurrentHashMap.newKeySet();
    private final Set<PlayerId> stoppedPlayers = ConcurrentHashMap.newKeySet();
    private volatile boolean throwing;
    private volatile String reason;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        ghost = normal("Ghost");
        bob = normal("Bob");
        platform.warps.warps.put("spawn", new Warps.Warp("spawn", "default", 1, 2, 3, "Someone"));
        platform.spawns.spawns.put("default", new Spawns.Spawn("default", 1, 1, 2, 3));
        for (PlayerInfo player : List.of(admin, ghost, bob)) {
            platform.commandPermissions.grantWarps(player.id());
            platform.commandPermissions.grantSpawn(player.id());
            platform.warps.standing.put(player.id(), new double[] {10, 64, -5});
            platform.spawns.standing.put(player.id(), new double[] {10, 64, -5});
            platform.spawns.inWorld.put(player.id(), "default");
            platform.tuning.worlds.put(player.id(), "default");
            platform.context.put(player.id(), new PlayerContext.Context("default", "", false));
        }
        acts = ControlCoreApi.get().playerActs();
        acts.guard(
                MOONS,
                new PlayerGuard() {
                    @Override
                    public Boolean mayAct(PlayerId player, PlayerAct act) {
                        if (throwing) {
                            throw new IllegalStateException("broken moon");
                        }
                        return !(stoppedPlayers.contains(player) && stopped.contains(act));
                    }

                    @Override
                    public Optional<String> reason(PlayerId player, PlayerAct act) {
                        return Optional.ofNullable(reason);
                    }
                },
                Set.of());
        stoppedPlayers.add(ghost.id());
        stopped.addAll(Set.of(PlayerAct.TRAVEL, PlayerAct.MESSAGE));
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(player.id(), NOT_ADMIN);
        return player;
    }

    private String run(String command, PlayerInfo player, Map<String, Object> args) {
        return platform.commands
                .run(command, player, args)
                .fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
    }

    private static String code(Result<?> result) {
        return result.isSuccess() ? "ok" : result.error().code();
    }

    private void tick(int seconds) {
        for (int i = 0; i < seconds; i++) {
            platform.clock.now = platform.clock.now.plusSeconds(1);
            platform.scheduler.runAll();
        }
    }

    // ---- travel

    @Test
    void aStoppedPlayerCannotAskForATeleport() {
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).isEqualTo("refused: " + STOPPED);
        assertThat(run("cc-tpahere", ghost, Map.of("player", "Bob"))).isEqualTo("refused: " + STOPPED);
        assertThat(ControlCoreApi.get().teleportRequests().open(ghost.id())).isEmpty();
        assertThat(ControlCoreApi.get().teleportRequests().open(bob.id())).isEmpty();
    }

    @Test
    void aStoppedPlayerCannotAcceptARequestToThemOrAskedToComeToThem() {
        assertThat(run("cc-tpa", bob, Map.of("player", "Ghost"))).doesNotStartWith("refused");
        assertThat(run("cc-tpaccept", ghost, Map.of())).isEqualTo("refused: " + STOPPED);
        assertThat(ControlCoreApi.get().teleportRequests().open(bob.id()))
                .singleElement()
                .matches(r -> !r.accepted());

        tick(61);
        stoppedPlayers.clear();
        tick(31);
        stoppedPlayers.add(ghost.id());
        assertThat(run("cc-tpahere", bob, Map.of("player", "Ghost"))).doesNotStartWith("refused");
        assertThat(run("cc-tpaccept", ghost, Map.of())).isEqualTo("refused: " + STOPPED);
        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void anAnswerCannotCarryATravellerWhoWasStoppedAfterAsking() {
        stoppedPlayers.clear();
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        stoppedPlayers.add(ghost.id());

        assertThat(run("cc-tpaccept", bob, Map.of())).isEqualTo("refused: " + NOT_THERE);
        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void theAccepterOfAStoppedTravellerGetsOnlyTheGeneralSentence() {
        stoppedPlayers.clear();
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        stoppedPlayers.add(ghost.id());
        reason = "Ghosts cannot walk.";
        platform.players.languages.put(ghost.id(), "pt-BR");
        platform.players.languages.put(bob.id(), "es-ES");

        var refused = platform.commands.run("cc-tpaccept", bob, Map.of());

        assertThat(refused.error().code()).isEqualTo(NOT_THERE);
        assertThat(refused.error().message().fallbackText()).isEqualTo("No puedes teletransportarte allí");
        assertThat(platform.messenger.textsTo(bob.id())).noneMatch(text -> text.contains("Ghosts cannot walk"));
        assertThat(platform.messenger.textsTo(ghost.id()))
                .singleElement()
                .asString()
                .startsWith("Você não pode fazer isso agora.")
                .contains("Ghosts cannot walk.");
        assertThat(platform.admin.moved).isEmpty();
    }

    @Test
    void theStoppedTravellerIsNotFloodedByAnAccepterWhoKeepsAccepting() {
        stoppedPlayers.clear();
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        stoppedPlayers.add(ghost.id());
        reason = "Ghosts cannot walk.";

        for (int i = 0; i < 5; i++) {
            run("cc-tpaccept", bob, Map.of());
        }
        assertThat(platform.messenger.textsTo(ghost.id())).hasSize(1);

        tick(4);
        run("cc-tpaccept", bob, Map.of());
        assertThat(platform.messenger.textsTo(ghost.id())).hasSize(2);
    }

    private void waitSeconds(String seconds) {
        assertThat(ControlCoreApi.get()
                        .settings()
                        .write(
                                net.ofatech.controlcore.domain.model.settings.SettingId.of("controlcore:teleport-wait"),
                                Optional.empty(),
                                seconds)
                        .isSuccess())
                .isTrue();
    }

    private long toldTheReason(PlayerInfo player) {
        return platform.messenger.textsTo(player.id()).stream()
                .filter(text -> text.contains("Ghosts cannot walk."))
                .count();
    }

    @Test
    void aTravellerNobodyStoppedIsMovedAfterTheWait() {
        stoppedPlayers.clear();
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        assertThat(run("cc-tpaccept", bob, Map.of())).doesNotStartWith("refused");

        tick(4);

        assertThat(platform.admin.moved).extracting(Map.Entry::getKey).containsExactly(ghost.id());
    }

    @Test
    void aTravellerStoppedDuringTheWaitIsNotMovedAndIsToldWhy() {
        stoppedPlayers.clear();
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        assertThat(run("cc-tpaccept", bob, Map.of())).doesNotStartWith("refused");
        stoppedPlayers.add(ghost.id());
        reason = "Ghosts cannot walk.";

        tick(4);

        assertThat(platform.admin.moved).isEmpty();
        assertThat(toldTheReason(ghost)).isEqualTo(1);
        assertThat(toldTheReason(bob)).isZero();
        assertThat(ControlCoreApi.get().teleportRequests().open(bob.id())).isEmpty();
    }

    @Test
    void aTravellerWhoIsTheOneAnsweringAndIsStoppedDuringTheWaitIsNotMovedEither() {
        stoppedPlayers.clear();
        assertThat(run("cc-tpahere", bob, Map.of("player", "Ghost"))).doesNotStartWith("refused");
        assertThat(run("cc-tpaccept", ghost, Map.of())).doesNotStartWith("refused");
        stoppedPlayers.add(ghost.id());
        reason = "Ghosts cannot walk.";

        tick(4);

        assertThat(platform.admin.moved).isEmpty();
        assertThat(toldTheReason(ghost)).isEqualTo(1);
        assertThat(toldTheReason(bob)).isZero();
    }

    @Test
    void onlyTheTravelActStopsTheMoveDuringTheWait() {
        stoppedPlayers.clear();
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        assertThat(run("cc-tpaccept", bob, Map.of())).doesNotStartWith("refused");
        stoppedPlayers.add(ghost.id());
        stopped.clear();
        stopped.add(PlayerAct.MESSAGE);
        tick(4);
        assertThat(platform.admin.moved).extracting(Map.Entry::getKey).containsExactly(ghost.id());

        tick(31);
        stoppedPlayers.clear();
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        assertThat(run("cc-tpaccept", bob, Map.of())).doesNotStartWith("refused");
        stoppedPlayers.add(ghost.id());
        stopped.clear();
        stopped.add(PlayerAct.TRAVEL);
        tick(4);
        assertThat(platform.admin.moved).hasSize(1);
    }

    @Test
    void aTravellerStoppedAfterTheWorldTookTheMoveIsNotMoved() {
        waitSeconds("0");
        stoppedPlayers.clear();
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        platform.admin.holdMoves = true;
        assertThat(run("cc-tpaccept", bob, Map.of())).doesNotStartWith("refused");
        stoppedPlayers.add(ghost.id());
        reason = "Ghosts cannot walk.";

        platform.admin.late.forEach(Runnable::run);

        assertThat(platform.admin.moved).isEmpty();
        assertThat(toldTheReason(ghost)).isEqualTo(1);
        assertThat(toldTheReason(bob)).isZero();
    }

    @Test
    void aStoppedPlayerCanStillDenyAndTakeBackARequest() {
        assertThat(run("cc-tpa", bob, Map.of("player", "Ghost"))).doesNotStartWith("refused");
        assertThat(run("cc-tpdeny", ghost, Map.of())).doesNotStartWith("refused");
        assertThat(ControlCoreApi.get().teleportRequests().open(bob.id())).isEmpty();
    }

    @Test
    void aStoppedPlayerCannotGoToAWarpOrASpawn() {
        var world = ControlCoreApi.get().world().actingFor(ghost.id());

        assertThat(code(world.warps().go(ghost.id(), "spawn").join())).isEqualTo(STOPPED);
        assertThat(code(world.spawn().go(ghost.id(), "").join())).isEqualTo(STOPPED);
        assertThat(platform.warps.moved).isEmpty();
        assertThat(platform.spawns.moved).isEmpty();
    }

    @Test
    void aPlayerStoppedWhileTheWorldTakesTheWarpOrSpawnMoveIsNotMoved() {
        stoppedPlayers.clear();
        var world = ControlCoreApi.get().world().actingFor(ghost.id());
        platform.warps.holdMoves = true;
        platform.spawns.holdMoves = true;
        var warp = world.warps().go(ghost.id(), "spawn");
        var spawn = world.spawn().go(ghost.id(), "");
        reason = "Ghosts cannot walk.";
        stoppedPlayers.add(ghost.id());

        platform.warps.late.forEach(Runnable::run);
        platform.spawns.late.forEach(Runnable::run);

        assertThat(platform.warps.moved).isEmpty();
        assertThat(platform.spawns.moved).isEmpty();
        assertThat(code(warp.join())).isEqualTo(STOPPED);
        assertThat(code(spawn.join())).isEqualTo(STOPPED);
        assertThat(warp.join().error().message().fallbackText()).contains("Ghosts cannot walk.");
    }

    @Test
    void aPlayerNobodyStoppedIsMovedWhenTheWorldTakesTheWarpOrSpawnMoveLate() {
        stoppedPlayers.clear();
        var world = ControlCoreApi.get().world().actingFor(ghost.id());
        platform.warps.holdMoves = true;
        platform.spawns.holdMoves = true;
        var warp = world.warps().go(ghost.id(), "spawn");
        var spawn = world.spawn().go(ghost.id(), "");

        platform.warps.late.forEach(Runnable::run);
        platform.spawns.late.forEach(Runnable::run);

        assertThat(code(warp.join())).isEqualTo("ok");
        assertThat(code(spawn.join())).isEqualTo("ok");
        assertThat(platform.warps.moved).hasSize(1);
        assertThat(platform.spawns.moved).hasSize(1);
    }

    @Test
    void whoMovesAStoppedPlayerIsNotCovered() {
        assertThat(code(ControlCoreApi.get()
                        .world()
                        .warps()
                        .go(ghost.id(), "spawn")
                        .join()))
                .isEqualTo("ok");
        assertThat(code(ControlCoreApi.get()
                        .world()
                        .actingFor(admin.id())
                        .spawn()
                        .go(ghost.id(), "")
                        .join()))
                .isEqualTo("ok");
        assertThat(code(ControlCoreApi.get()
                        .world()
                        .actingFor(bob.id())
                        .warps()
                        .go(bob.id(), "spawn")
                        .join()))
                .isEqualTo("ok");
    }

    @Test
    void aPlayerNobodyStoppedTravelsAsBefore() {
        stoppedPlayers.clear();

        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        assertThat(code(ControlCoreApi.get()
                        .world()
                        .actingFor(ghost.id())
                        .warps()
                        .go(ghost.id(), "spawn")
                        .join()))
                .isEqualTo("ok");
    }

    // ---- messages

    @Test
    void aStoppedPlayerCannotSendFromTheCommandsTheApiOrThePage() {
        assertThat(run("cc-msg", ghost, Map.of("player", "Bob", "text", "hi"))).isEqualTo("refused: " + STOPPED);
        assertThat(ControlCoreApi.get()
                        .messages()
                        .send(ghost.id(), bob.id(), "hi")
                        .error()
                        .code())
                .isEqualTo(STOPPED);
        stoppedPlayers.remove(ghost.id());
        run("cc-msg", bob, Map.of("player", "Ghost", "text", "boo"));
        stoppedPlayers.add(ghost.id());
        assertThat(run("cc-reply", ghost, Map.of("text", "hi"))).isEqualTo("refused: " + STOPPED);

        HubView hub = open(ghost);
        click(ghost, hub, bob.id().toString(), null);
        HubView.View after = click(ghost, hub, "message:" + bob.id(), "hi");

        assertThat(after.notice()).contains("can't do that right now");
        assertThat(platform.messenger.textsTo(bob.id())).noneMatch(text -> text.contains("hi"));
    }

    @Test
    void aStoppedPlayerStillReceivesAndCanIgnore() {
        assertThat(run("cc-msg", bob, Map.of("player", "Ghost", "text", "boo"))).doesNotStartWith("refused");

        assertThat(platform.messenger.textsTo(ghost.id())).anyMatch(text -> text.contains("boo"));
        assertThat(run("cc-ignore", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
    }

    @Test
    void theRefusalGivesTheGuardsReasonInOneLine() {
        reason = "You are a ghost.\nGo back.";

        assertThat(run("cc-msg", ghost, Map.of("player", "Bob", "text", "hi"))).isEqualTo("refused: " + STOPPED);
        assertThat(platform.commands
                        .run("cc-msg", ghost, Map.of("player", "Bob", "text", "hi"))
                        .error()
                        .message()
                        .fallbackText())
                .isEqualTo("You can't do that right now. You are a ghost. Go back.");
    }

    // ---- both

    @Test
    void aGuardStoppingOnlyOneActLeavesTheOthersWorking() {
        stopped.clear();
        stopped.add(PlayerAct.MESSAGE);
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        assertThat(run("cc-msg", ghost, Map.of("player", "Bob", "text", "hi"))).isEqualTo("refused: " + STOPPED);

        stopped.clear();
        stopped.add(PlayerAct.TRAVEL);
        assertThat(run("cc-msg", ghost, Map.of("player", "Bob", "text", "hi"))).doesNotStartWith("refused");
    }

    @Test
    void aGuardStoppingOnlyMessagesLeavesWarpAndSpawnWorking() {
        stopped.clear();
        stopped.add(PlayerAct.MESSAGE);
        var world = ControlCoreApi.get().world().actingFor(ghost.id());

        assertThat(code(world.warps().go(ghost.id(), "spawn").join())).isEqualTo("ok");
        assertThat(code(world.spawn().go(ghost.id(), "").join())).isEqualTo("ok");
    }

    @Test
    void aGuardStoppingOnlyMessagesLeavesAnsweringATeleportWorking() {
        stopped.clear();
        stopped.add(PlayerAct.MESSAGE);

        assertThat(run("cc-tpa", bob, Map.of("player", "Ghost"))).doesNotStartWith("refused");
        assertThat(run("cc-tpaccept", ghost, Map.of())).doesNotStartWith("refused");
        tick(61);
        tick(31);
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        assertThat(run("cc-tpaccept", bob, Map.of())).doesNotStartWith("refused");
    }

    @Test
    void aGuardStoppingOnlyTravelLeavesMessagesWorking() {
        stopped.clear();
        stopped.add(PlayerAct.TRAVEL);

        assertThat(run("cc-msg", ghost, Map.of("player", "Bob", "text", "hi"))).doesNotStartWith("refused");
    }

    @Test
    void aBrokenGuardLetsTravelAndMessagesThrough() {
        throwing = true;

        assertThat(run("cc-msg", ghost, Map.of("player", "Bob", "text", "hi"))).doesNotStartWith("refused");
        assertThat(run("cc-tpa", ghost, Map.of("player", "Bob"))).doesNotStartWith("refused");
        assertThat(code(ControlCoreApi.get()
                        .world()
                        .actingFor(ghost.id())
                        .warps()
                        .go(ghost.id(), "spawn")
                        .join()))
                .isEqualTo("ok");
    }

    @Test
    void anAdminIsNeverStopped() {
        stoppedPlayers.add(admin.id());

        assertThat(run("cc-msg", admin, Map.of("player", "Bob", "text", "hi"))).doesNotStartWith("refused");
        assertThat(run("cc-tpa", admin, Map.of("player", "Bob"))).doesNotStartWith("refused");
        assertThat(acts.may(admin.id(), PlayerAct.TRAVEL)).isTrue();
    }

    @Test
    void anIgnoredModStopsNothing() {
        assertThat(ControlCoreApi.get()
                        .settings()
                        .write(
                                net.ofatech.controlcore.domain.model.settings.SettingId.of(
                                        "controlcore:player-checks-ignored-mods"),
                                Optional.empty(),
                                MOONS)
                        .isSuccess())
                .isTrue();

        assertThat(run("cc-msg", ghost, Map.of("player", "Bob", "text", "hi"))).doesNotStartWith("refused");
    }

    @Test
    void theTypedTextIsInNoLog() {
        run("cc-msg", ghost, Map.of("player", "Bob", "text", "secretword"));
        throwing = true;
        run("cc-msg", ghost, Map.of("player", "Bob", "text", "secretword"));

        assertThat(platform.log.contains("secretword")).isFalse();
    }

    private HubView open(PlayerInfo player) {
        assertThat(platform.commands
                        .run("cc-hub", player, Map.of("page", "controlcore:people"))
                        .isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    private static HubView.View click(PlayerInfo player, HubView hub, String elementId, String value) {
        HubView.View now = hub.current();
        HubView.View[] after = new HubView.View[1];
        net.ofatech.controlcore.application.history.ChangeContext.fromPanel(
                player.id(),
                player.name(),
                () -> after[0] = hub.click(now.pageId(), now.cardId(), elementId, Optional.ofNullable(value))
                        .orElseThrow());
        return after[0];
    }

    @SuppressWarnings("unused")
    private static List<String> cards(HubView hub) {
        return hub.current().elements().stream()
                .filter(CardGrid.class::isInstance)
                .flatMap(grid -> ((CardGrid) grid).cards().stream())
                .map(card -> card.title().fallback())
                .toList();
    }
}
