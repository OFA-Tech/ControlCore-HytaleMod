package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin.Spot;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.ports.game.Warps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** An admin who moves a frozen player: the player stays frozen at the new place, not pulled back to the old one. */
class FrozenPlayerMovesRuntimeTest extends RuntimeTestBase {

    private static final Spot HERE = new Spot("default", 1, 64, 1);
    private static final Spot THERE = new Spot("default", 500, 70, 500);
    private static final Spot OTHER_WORLD = new Spot("nether", 20, 70, 20);

    private PlayerInfo admin;
    private PlayerInfo builder;
    private PlayersView view;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        builder = platform.players.join("Builder");
        for (PlayerInfo player : List.of(admin, builder)) {
            platform.connectedPublisher.publish(new PlayerJoined(player));
            platform.commandPermissions.grantWarps(player.id());
            platform.commandPermissions.grantSpawn(player.id());
            platform.spawns.standing.put(player.id(), new double[] {10, 64, -5});
            platform.spawns.inWorld.put(player.id(), "default");
            platform.tuning.worlds.put(player.id(), "default");
        }
        platform.warps.warps.put("hub", new Warps.Warp("hub", "default", 1, 2, 3, "Someone"));
        platform.spawns.spawns.put("default", new Spawns.Spawn("default", 1, 1, 2, 3));
        platform.admin.spots.put(builder.id(), HERE);
        platform.admin.spots.put(admin.id(), THERE);
        platform.commands.run(COMMAND, admin, Map.of());
        view = platform.controlPanel.lastContent.players().orElseThrow();
        assertThat(view.freeze("Builder", true).join().isSuccess()).isTrue();
    }

    private void bring() {
        assertThat(view.bring(builder.id().value().toString()).join().isSuccess())
                .isTrue();
    }

    private long timers() {
        return platform.scheduler.entries.stream()
                .filter(entry -> !entry.cancelled && entry.period != null)
                .count();
    }

    /** One round of the timers that run again and again; the short waits stay. */
    private void tick() {
        platform.scheduler.entries.stream()
                .filter(entry -> !entry.cancelled && entry.period != null)
                .toList()
                .forEach(entry -> entry.work.run());
    }

    /** The short waits are over, as many times as they ask again; the repeating timers are left alone. */
    private void waitsOver() {
        for (int round = 0; round < 8; round++) {
            platform.scheduler.entries.stream()
                    .filter(entry -> !entry.cancelled && entry.period == null)
                    .toList()
                    .forEach(entry -> {
                        entry.cancelled = true;
                        entry.work.run();
                    });
        }
    }

    private void settle() {
        platform.scheduler.runAll();
        platform.scheduler.runAll();
        platform.scheduler.runAll();
    }

    @Test
    void bringingAFrozenPlayerKeepsThemFrozenAtTheNewPlace() {
        bring();
        settle();

        assertThat(platform.admin.heldBack).isEmpty();
        assertThat(platform.admin.spots.get(builder.id())).isEqualTo(THERE);
    }

    @Test
    void theNewPlaceIsHeldAfterTheMove() {
        bring();
        settle();
        platform.admin.spots.put(builder.id(), new Spot("default", 530, 70, 500));
        platform.scheduler.runAll();

        assertThat(platform.admin.heldBack).containsExactly(builder.id() + "@500.0,70.0,500.0");
    }

    @Test
    void bringingAFrozenPlayerFromAnotherWorldKeepsThemInTheNewWorld() {
        platform.admin.spots.put(admin.id(), OTHER_WORLD);
        bring();
        settle();

        assertThat(platform.admin.heldBack).isEmpty();
        assertThat(platform.admin.spots.get(builder.id())).isEqualTo(OTHER_WORLD);
    }

    @Test
    void aMoveThatLandsAfterItsAnswerIsNotReadAsTheOldPlace() {
        platform.admin.landLate = true;
        bring();
        platform.scheduler.runAll();
        platform.admin.landings.forEach(Runnable::run);
        settle();

        assertThat(platform.admin.heldBack).isEmpty();
        assertThat(platform.admin.spots.get(builder.id())).isEqualTo(THERE);
    }

    @Test
    void aHoldTickBetweenTheMoveAndTheAnswerPullsNobodyBack() {
        platform.admin.holdAnswers = true;
        var answer = view.bring(builder.id().value().toString());
        platform.scheduler.runAll();
        platform.admin.answers.forEach(Runnable::run);
        assertThat(answer.join().isSuccess()).isTrue();
        settle();

        assertThat(platform.admin.heldBack).isEmpty();
        assertThat(platform.admin.spots.get(builder.id())).isEqualTo(THERE);
    }

    @Test
    void aMoveTheGameRefusesKeepsTheOldPlaceHeld() {
        platform.admin.failTeleports = true;
        assertThat(view.bring(builder.id().value().toString()).join().isFailure())
                .isTrue();
        settle();
        assertThat(platform.admin.heldBack).isEmpty();

        platform.admin.spots.put(builder.id(), THERE);
        platform.scheduler.runAll();

        assertThat(platform.admin.heldBack).containsExactly(builder.id() + "@1.0,64.0,1.0");
    }

    @Test
    void sendingAFrozenPlayerToAWarpKeepsThemFrozenThere() {
        assertThat(ControlCoreApi.get()
                        .world()
                        .actingFor(admin.id())
                        .warps()
                        .go(builder.id(), "hub")
                        .join()
                        .isSuccess())
                .isTrue();
        platform.scheduler.runAll();
        platform.admin.spots.put(builder.id(), THERE);
        settle();

        assertThat(platform.admin.heldBack).isEmpty();
        assertThat(platform.admin.spots.get(builder.id())).isEqualTo(THERE);
    }

    @Test
    void sendingAFrozenPlayerToTheSpawnKeepsThemFrozenThere() {
        assertThat(ControlCoreApi.get()
                        .world()
                        .actingFor(admin.id())
                        .spawn()
                        .go(builder.id(), "")
                        .join()
                        .isSuccess())
                .isTrue();
        platform.scheduler.runAll();
        platform.admin.spots.put(builder.id(), THERE);
        settle();

        assertThat(platform.admin.heldBack).isEmpty();
        assertThat(platform.admin.spots.get(builder.id())).isEqualTo(THERE);
    }

    @Test
    void aWarpOrSpawnTheGameRefusesKeepsTheOldPlaceHeld() {
        platform.warps.goFails = true;
        assertThat(ControlCoreApi.get()
                        .world()
                        .actingFor(admin.id())
                        .warps()
                        .go(builder.id(), "hub")
                        .join()
                        .isFailure())
                .isTrue();
        settle();
        platform.admin.spots.put(builder.id(), THERE);
        platform.scheduler.runAll();

        assertThat(platform.admin.heldBack).containsExactly(builder.id() + "@1.0,64.0,1.0");
    }

    @Test
    void aFrozenPlayerWhoWarpsThemselvesIsStillHeldAtTheOldPlace() {
        var went = ControlCoreApi.get()
                .world()
                .actingFor(builder.id())
                .warps()
                .go(builder.id(), "hub")
                .join();
        platform.scheduler.runAll();
        if (went.isSuccess()) {
            platform.admin.spots.put(builder.id(), THERE);
        }
        settle();

        assertThat(platform.admin.spots.get(builder.id())).isEqualTo(HERE);
    }

    @Test
    void anUnfreezeWhileTheMoveIsOnItsWayStartsNoHold() {
        platform.admin.holdAnswers = true;
        var answer = view.bring(builder.id().value().toString());
        assertThat(view.freeze("Builder", false).join().isSuccess()).isTrue();
        tick();
        long idle = timers();
        platform.admin.answers.forEach(Runnable::run);
        assertThat(answer.join().isSuccess()).isTrue();
        waitsOver();

        assertThat(timers()).isEqualTo(idle);
        platform.admin.spots.put(builder.id(), OTHER_WORLD);
        settle();
        assertThat(platform.admin.heldBack).isEmpty();
        assertThat(platform.admin.spots.get(builder.id())).isEqualTo(OTHER_WORLD);
    }

    @Test
    void aFrozenPlayerWhoIsNotHeldYetIsMovedAndThenHeldAtTheNewPlace() {
        platform.connectedPublisher.publish(new PlayerLeft(builder));
        platform.players.leave(builder);
        PlayerInfo back = platform.players.join("Builder");
        platform.connectedPublisher.publish(new PlayerJoined(back));
        platform.admin.spots.put(back.id(), HERE);

        assertThat(view.bring(back.id().value().toString()).join().isSuccess()).isTrue();
        settle();
        platform.admin.spots.put(back.id(), new Spot("default", 530, 70, 500));
        platform.scheduler.runAll();

        assertThat(platform.admin.heldBack).containsExactly(back.id() + "@500.0,70.0,500.0");
    }

    @Test
    void aFrozenPlayerWhoIsNotHeldYetAndWhoseMoveFailsIsHeldWhereTheyAre() {
        platform.connectedPublisher.publish(new PlayerLeft(builder));
        platform.players.leave(builder);
        PlayerInfo back = platform.players.join("Builder");
        platform.connectedPublisher.publish(new PlayerJoined(back));
        platform.admin.spots.put(back.id(), HERE);
        platform.admin.failTeleports = true;

        assertThat(view.bring(back.id().value().toString()).join().isFailure()).isTrue();
        settle();
        platform.admin.spots.put(back.id(), THERE);
        platform.scheduler.runAll();

        assertThat(platform.admin.heldBack).containsExactly(back.id() + "@1.0,64.0,1.0");
    }

    @Test
    void anUnfreezeWhileAMoveFailsStartsNoHoldTimer() {
        platform.admin.holdAnswers = true;
        platform.admin.failTeleports = true;
        var answer = view.bring(builder.id().value().toString());
        assertThat(view.freeze("Builder", false).join().isSuccess()).isTrue();
        tick();
        long idle = timers();
        platform.admin.answers.forEach(Runnable::run);
        assertThat(answer.join().isFailure()).isTrue();
        waitsOver();

        assertThat(timers()).isEqualTo(idle);
        platform.admin.spots.put(builder.id(), OTHER_WORLD);
        settle();
        assertThat(platform.admin.heldBack).isEmpty();
        assertThat(platform.admin.spots.get(builder.id())).isEqualTo(OTHER_WORLD);
    }

    @Test
    void aLeaveWhileAMoveFailsStartsNoHoldTimer() {
        platform.admin.holdAnswers = true;
        platform.admin.failTeleports = true;
        var answer = view.bring(builder.id().value().toString());
        platform.connectedPublisher.publish(new PlayerLeft(builder));
        platform.players.leave(builder);
        tick();
        long idle = timers();
        platform.admin.answers.forEach(Runnable::run);
        answer.join();
        waitsOver();

        assertThat(timers()).isEqualTo(idle);
        platform.admin.spots.put(builder.id(), OTHER_WORLD);
        settle();
        assertThat(platform.admin.heldBack).isEmpty();
    }

    @Test
    void aPlayerWhoLeavesWhileTheMoveIsOnItsWayStartsNoHold() {
        platform.admin.holdAnswers = true;
        var answer = view.bring(builder.id().value().toString());
        platform.connectedPublisher.publish(new PlayerLeft(builder));
        platform.players.leave(builder);
        tick();
        long idle = timers();
        platform.admin.answers.forEach(Runnable::run);
        answer.join();
        waitsOver();

        assertThat(timers()).isEqualTo(idle);
        platform.admin.spots.put(builder.id(), OTHER_WORLD);
        settle();
        assertThat(platform.admin.heldBack).isEmpty();
    }
}
