package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.SpawnApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CC-117: Hytale's own spawn, with Hytale's permissions, the config mark Hytale's reset forgets, and History. */
class SpawnRuntimeTest extends RuntimeTestBase {

    private static final List<String> ADMIN_NODES = List.of(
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
    private PlayerInfo builder;
    private PlayerInfo other;
    private PlayerInfo noTeleport;
    private SpawnApi trusted;
    private SpawnApi asBuilder;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        builder = platform.players.join("Builder");
        other = platform.players.join("Other");
        noTeleport = platform.players.join("NoTeleport");
        List<String> notAdmin = FakePlatform.andActionNodes(ADMIN_NODES);
        List<String> withoutTeleport = notAdmin.stream()
                .filter(node -> !node.equals("players.teleport"))
                .toList();
        platform.deniedNodesFor.put(builder.id(), withoutTeleport);
        platform.deniedNodesFor.put(other.id(), withoutTeleport);
        platform.deniedNodesFor.put(noTeleport.id(), notAdmin);
        for (PlayerInfo player : List.of(admin, builder, other, noTeleport)) {
            platform.connectedPublisher.publish(new PlayerJoined(player));
            platform.commandPermissions.grantSpawn(player.id());
            platform.spawns.standing.put(player.id(), new double[] {10, 64, -5});
            platform.spawns.inWorld.put(player.id(), "default");
            platform.tuning.worlds.put(player.id(), "default");
        }
        platform.spawns.spawns.put("default", new Spawns.Spawn("default", 1, 1, 2, 3));
        platform.spawns.spawns.put("nether", new Spawns.Spawn("nether", 1, 100, 50, 100));
        trusted = ControlCoreApi.get().world().spawn();
        asBuilder = ControlCoreApi.get().world().actingFor(builder.id()).spawn();
    }

    private static String code(Result<?> result) {
        assertThat(result.isFailure()).as("%s", result).isTrue();
        return result.error().code();
    }

    private static void ok(Result<?> result) {
        assertThat(result.isSuccess()).as("%s", result).isTrue();
    }

    private ChangeRecord last() {
        return platform.changeLog.records.getLast();
    }

    private long spawnRecords() {
        return platform.changeLog.records.stream()
                .filter(record -> record.kind() == Kind.SPAWN)
                .count();
    }

    // ---- the list

    @Test
    void listsTheWorldsForAnyoneHytaleLetsUseASpawnCommand() {
        assertThat(asBuilder.list()).extracting(SpawnApi.Spawn::world).containsExactlyInAnyOrder("default", "nether");
    }

    @Test
    void listIsEmptyForSomebodyWithNoSpawnRight() {
        PlayerInfo stranger = platform.players.join("Stranger");
        assertThat(ControlCoreApi.get().world().actingFor(stranger.id()).spawn().list())
                .isEmpty();
        platform.commandPermissions.set(builder.id(), "spawn", false);
        platform.commandPermissions.set(builder.id(), "spawn <1>", false);
        platform.commandPermissions.set(builder.id(), "spawn set", false);
        platform.commandPermissions.set(builder.id(), "spawn set default", false);
        assertThat(asBuilder.list()).isEmpty();
    }

    @Test
    void listIsEmptyWhenThePermissionCannotBeResolved() {
        platform.commandPermissions.fails = true;
        assertThat(asBuilder.list()).isEmpty();
        assertThat(platform.log.contains("spawn")).isTrue();
    }

    @Test
    void aModWithoutActingForSeesEveryWorld() {
        assertThat(trusted.list()).hasSize(2);
    }

    @Test
    void aSpawnHytaleHasNotWorkedOutYetIsShownAsNotANumber() {
        platform.spawns.spawns.put("moon", new Spawns.Spawn("moon", 1, 5, Double.NaN, 7));
        SpawnApi.Spawn moon = trusted.list().stream()
                .filter(spawn -> spawn.world().equals("moon"))
                .findFirst()
                .orElseThrow();
        assertThat(moon.y()).isNaN();
    }

    @Test
    void nothingWorksWhileHytalesPluginIsOff() {
        platform.spawns.available = false;
        assertThat(trusted.available()).isFalse();
        assertThat(trusted.list()).isEmpty();
        assertThat(code(trusted.go(builder.id(), "default").join())).isEqualTo("Spawn.Unavailable");
        assertThat(code(trusted.set(builder.id()).join())).isEqualTo("Spawn.Unavailable");
        assertThat(code(trusted.reset("default").join())).isEqualTo("Spawn.Unavailable");
        assertThat(platform.spawns.moved).isEmpty();
        assertThat(platform.spawns.markedChanged).isEmpty();
    }

    // ---- go

    @Test
    void goMovesThePlayerToTheSpawnOfTheirOwnWorldWhenNoWorldIsGiven() {
        assertThat(asBuilder.go(builder.id(), "").join().value()).isEqualTo("default");
        assertThat(platform.spawns.moved).containsExactly(builder.id() + "->default");
    }

    @Test
    void goMovesThePlayerToAnotherWorldsSpawn() {
        ok(asBuilder.go(builder.id(), "nether").join());
        assertThat(platform.spawns.moved).containsExactly(builder.id() + "->nether");
    }

    @Test
    void goIsRefusedWithoutHytalesSpawnPermission() {
        platform.commandPermissions.set(builder.id(), "spawn", false);
        assertThat(code(asBuilder.go(builder.id(), "").join())).isEqualTo("Spawn.Forbidden");
        assertThat(platform.spawns.moved).isEmpty();
    }

    @Test
    void goIsRefusedWhenHytalesPermissionCannotBeFound() {
        PlayerInfo stranger = platform.players.join("Stranger");
        platform.tuning.worlds.put(stranger.id(), "default");
        platform.deniedNodesFor.put(
                stranger.id(),
                FakePlatform.andActionNodes(ADMIN_NODES).stream()
                        .filter(node -> !node.equals("players.teleport"))
                        .toList());
        SpawnApi them = ControlCoreApi.get().world().actingFor(stranger.id()).spawn();
        assertThat(code(them.go(stranger.id(), "").join())).isEqualTo("Spawn.PermissionUnknown");
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.go(builder.id(), "").join())).isEqualTo("Spawn.PermissionUnknown");
        assertThat(platform.spawns.moved).isEmpty();
    }

    @Test
    void movingYourselfNeedsOnlyHytalesPermissionNotTheTeleportRight() {
        SpawnApi them = ControlCoreApi.get().world().actingFor(noTeleport.id()).spawn();
        ok(them.go(noTeleport.id(), "").join());
        assertThat(platform.spawns.moved).containsExactly(noTeleport.id() + "->default");
    }

    @Test
    void movingAnotherPlayerNeedsControlCoresTeleportRightAsWell() {
        SpawnApi them = ControlCoreApi.get().world().actingFor(noTeleport.id()).spawn();
        assertThat(code(them.go(other.id(), "").join())).isEqualTo("Players.Forbidden");
        assertThat(platform.spawns.moved).isEmpty();
    }

    @Test
    void withoutHytalesPermissionNeitherMovingYourselfNorAnotherIsAllowed() {
        platform.commandPermissions.set(noTeleport.id(), "spawn", false);
        SpawnApi them = ControlCoreApi.get().world().actingFor(noTeleport.id()).spawn();
        assertThat(code(them.go(noTeleport.id(), "").join())).isEqualTo("Spawn.Forbidden");
        assertThat(code(them.go(other.id(), "").join())).isEqualTo("Spawn.Forbidden");
        assertThat(platform.spawns.moved).isEmpty();
    }

    @Test
    void goAsksNoModTeleportGuard() {
        boolean[] asked = {false};
        ControlCoreApi.get().teleportRequests().guard("mymod", (traveller, who, from, to) -> {
            asked[0] = true;
            return false;
        });
        ok(asBuilder.go(builder.id(), "").join());
        assertThat(asked[0]).isFalse();
    }

    @Test
    void sendingAnotherPlayerNeedsHytalesSendPermissionAsWell() {
        platform.commandPermissions.set(builder.id(), "spawn <1>", false);
        assertThat(code(asBuilder.go(other.id(), "").join())).isEqualTo("Spawn.Forbidden");
        assertThat(platform.spawns.moved).isEmpty();
        ok(asBuilder.go(builder.id(), "").join());
    }

    @Test
    void sendingAnotherPlayerIsRefusedWhenTheSendPermissionCannotBeFound() {
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.go(other.id(), "").join())).isEqualTo("Spawn.PermissionUnknown");
        assertThat(platform.spawns.moved).isEmpty();
    }

    @Test
    void sendingAnotherPlayerMovesThemToTheSpawnOfTheirWorld() {
        ok(asBuilder.go(other.id(), "").join());
        assertThat(platform.spawns.moved).containsExactly(other.id() + "->default");
    }

    @Test
    void sendingAnAdminIsRefusedForAPlayerWhoIsNotOne() {
        assertThat(code(asBuilder.go(admin.id(), "").join())).isEqualTo("Players.ProtectedAdmin");
        assertThat(platform.spawns.moved).isEmpty();
    }

    @Test
    void goWithAnUnknownWorldOrALeftPlayerSaysSo() {
        assertThat(code(asBuilder.go(builder.id(), "nowhere").join())).isEqualTo("Spawn.UnknownWorld");
        platform.players.leave(other);
        assertThat(code(trusted.go(other.id(), "default").join())).isEqualTo("Players.NotOnline");
    }

    @Test
    void goWithNoWorldGivenForAPlayerInNoWorldSaysUnknownWorld() {
        platform.tuning.worlds.remove(builder.id());
        assertThat(code(asBuilder.go(builder.id(), "").join())).isEqualTo("Spawn.UnknownWorld");
    }

    @Test
    void goTellsWhenHytaleCouldNotMoveThePlayer() {
        platform.spawns.goFails = true;
        assertThat(code(asBuilder.go(builder.id(), "").join())).isEqualTo("Spawn.Failed");
    }

    @Test
    void goWritesNoHistory() {
        ok(asBuilder.go(builder.id(), "").join());
        assertThat(spawnRecords()).isZero();
    }

    // ---- set

    @Test
    void setMakesWhereThePlayerStandsTheSpawnTellsHytaleTheConfigChangedAndWritesHistory() {
        Result<String> done = asBuilder.set(builder.id()).join();
        assertThat(done.value()).isEqualTo("default");
        assertThat(platform.spawns.spawns.get("default").x()).isEqualTo(10);
        assertThat(platform.spawns.markedChanged).containsExactly("default");
        ChangeRecord record = last();
        assertThat(record.kind()).isEqualTo(Kind.SPAWN);
        assertThat(record.target()).isEqualTo("default");
        assertThat(whole(record.oldValue()).where()).isEqualTo("1, 2, 3");
        assertThat(whole(record.oldValue()).provider()).isEmpty();
        assertThat(whole(record.newValue()).where()).isEqualTo("10, 64, -5");
        assertThat(whole(record.newValue()).provider()).isNotEmpty();
        assertThat(record.actor().player()).contains(builder.id());
        assertThat(record.source()).isEqualTo(ChangeRecord.Source.API);
    }

    private static Spawns.Whole whole(String stored) {
        return Spawns.Whole.parse(stored).orElseThrow();
    }

    @Test
    void aSpawnWithSeveralPointsIsReplacedAndHistoryNamesHowManyWereThrownAway() {
        platform.spawns.spawns.put("default", new Spawns.Spawn("default", 3, 1, 2, 3));
        platform.spawns.providers.put("default", "{\"Type\":\"Individual\"}");
        ok(asBuilder.set(builder.id()).join());
        assertThat(whole(last().oldValue()).where()).isEqualTo("1, 2, 3 (3 points)");
        assertThat(whole(last().oldValue()).provider()).isEqualTo("{\"Type\":\"Individual\"}");
        assertThat(whole(last().newValue()).where()).isEqualTo("10, 64, -5");
    }

    @Test
    void setIsRefusedWithoutHytalesSetPermission() {
        platform.commandPermissions.set(builder.id(), "spawn set", false);
        assertThat(code(asBuilder.set(builder.id()).join())).isEqualTo("Spawn.Forbidden");
        assertThat(platform.spawns.markedChanged).isEmpty();
        assertThat(platform.spawns.spawns.get("default").x()).isEqualTo(1);
        assertThat(spawnRecords()).isZero();
    }

    @Test
    void theSetPermissionIsNotTheDefaultPermission() {
        platform.commandPermissions.set(builder.id(), "spawn set default", false);
        ok(asBuilder.set(builder.id()).join());
        platform.commandPermissions.set(builder.id(), "spawn set default", true);
        platform.commandPermissions.set(builder.id(), "spawn set", false);
        assertThat(code(asBuilder.set(builder.id()).join())).isEqualTo("Spawn.Forbidden");
    }

    @Test
    void setIsRefusedWhenThePermissionCannotBeFound() {
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.set(builder.id()).join())).isEqualTo("Spawn.PermissionUnknown");
        assertThat(platform.spawns.markedChanged).isEmpty();
        assertThat(spawnRecords()).isZero();
    }

    @Test
    void aPlayerCannotSetTheSpawnAtAnotherPlayersFeet() {
        assertThat(code(asBuilder.set(other.id()).join())).isEqualTo("Spawn.Forbidden");
        assertThat(platform.spawns.markedChanged).isEmpty();
    }

    @Test
    void aModCanSetTheSpawnAtAPlayersFeet() {
        ok(trusted.set(other.id()).join());
        assertThat(last().actor().player()).isEmpty();
    }

    @Test
    void setForAPlayerWhoLeftFailsCleanly() {
        platform.spawns.standing.remove(other.id());
        assertThat(code(trusted.set(other.id()).join())).isEqualTo("Players.NotOnline");
        assertThat(spawnRecords()).isZero();
    }

    // ---- reset

    @Test
    void resetClearsTheOwnSpawnTellsHytaleTheConfigChangedAndWritesHistory() {
        platform.spawns.defaults.put("default", new Spawns.Spawn("default", 1, 0, 70, 0));
        Result<String> done = asBuilder.reset("default").join();
        assertThat(done.value()).isEqualTo("default");
        assertThat(platform.spawns.markedChanged).containsExactly("default");
        ChangeRecord record = last();
        assertThat(record.kind()).isEqualTo(Kind.SPAWN);
        assertThat(record.target()).isEqualTo("default");
        assertThat(whole(record.oldValue()).where()).isEqualTo("1, 2, 3");
        assertThat(whole(record.newValue()).provider()).isEmpty();
        assertThat(record.actor().player()).contains(builder.id());
    }

    @Test
    void resetIsRefusedWithoutHytalesDefaultPermission() {
        platform.commandPermissions.set(builder.id(), "spawn set default", false);
        assertThat(code(asBuilder.reset("default").join())).isEqualTo("Spawn.Forbidden");
        assertThat(platform.spawns.markedChanged).isEmpty();
        assertThat(spawnRecords()).isZero();
    }

    @Test
    void theDefaultPermissionIsNotTheSetPermission() {
        platform.commandPermissions.set(builder.id(), "spawn set", false);
        ok(asBuilder.reset("default").join());
    }

    @Test
    void resetIsRefusedWhenThePermissionCannotBeFound() {
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.reset("default").join())).isEqualTo("Spawn.PermissionUnknown");
        assertThat(platform.spawns.markedChanged).isEmpty();
    }

    @Test
    void resetOfAWorldThatIsNotThereSaysSo() {
        assertThat(code(asBuilder.reset("nowhere").join())).isEqualTo("Spawn.UnknownWorld");
        assertThat(code(asBuilder.reset("").join())).isEqualTo("Spawn.UnknownWorld");
        assertThat(spawnRecords()).isZero();
    }

    // ---- actingFor and History

    @Test
    void actingForOnTheWorldSectionCarriesToTheSpawnSection() {
        PlayerInfo stranger = platform.players.join("Stranger");
        SpawnApi them = ControlCoreApi.get().world().actingFor(stranger.id()).spawn();
        assertThat(code(them.reset("default").join())).isEqualTo("Spawn.PermissionUnknown");
        assertThat(trusted.actingFor(stranger.id()).list()).isEmpty();
    }

    // the undo is in SpawnUndoRuntimeTest
}
