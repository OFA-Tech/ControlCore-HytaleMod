package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.WarpsApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.ports.game.Warps;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CC-116: Hytale's own warps, with Hytale's permissions, the events its plain calls skip, and History. */
class WarpsRuntimeTest extends RuntimeTestBase {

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
    private WarpsApi trusted;
    private WarpsApi asBuilder;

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
            platform.commandPermissions.grantWarps(player.id());
            platform.warps.standing.put(player.id(), new double[] {10, 64, -5});
        }
        trusted = ControlCoreApi.get().world().warps();
        asBuilder = ControlCoreApi.get().world().actingFor(builder.id()).warps();
    }

    private static String code(Result<?> result) {
        assertThat(result.isFailure()).as("%s", result).isTrue();
        return result.error().code();
    }

    private static void ok(Result<?> result) {
        assertThat(result.isSuccess()).as("%s", result).isTrue();
    }

    private void warp(String id) {
        platform.warps.warps.put(id, new Warps.Warp(id, "default", 1, 2, 3, "Someone"));
    }

    private ChangeRecord last() {
        return platform.changeLog.records.getLast();
    }

    private long warpRecords() {
        return platform.changeLog.records.stream()
                .filter(record -> record.kind() == Kind.WARP)
                .count();
    }

    // ---- the list

    @Test
    void listsWarpsForAnyoneHytaleLetsList() {
        warp("spawn");
        assertThat(asBuilder.list()).extracting(WarpsApi.Warp::id).containsExactly("spawn");
    }

    @Test
    void listIsEmptyWithoutHytalesListPermission() {
        warp("spawn");
        platform.commandPermissions.set(builder.id(), "warp list", false);
        assertThat(asBuilder.list()).isEmpty();
    }

    @Test
    void listIsEmptyWhenThePermissionCannotBeFound() {
        warp("spawn");
        platform.commandPermissions.fails = true;
        assertThat(asBuilder.list()).isEmpty();
        assertThat(platform.log.contains("warp list")).isTrue();
    }

    @Test
    void listIsEmptyWhenHytaleHasNoSuchCommand() {
        warp("spawn");
        PlayerInfo stranger = platform.players.join("Stranger");
        assertThat(ControlCoreApi.get().world().actingFor(stranger.id()).warps().list())
                .isEmpty();
    }

    @Test
    void aModWithoutActingForSeesEveryWarp() {
        warp("spawn");
        assertThat(trusted.list()).hasSize(1);
    }

    @Test
    void nothingWorksWhileHytalesPluginIsOff() {
        warp("spawn");
        platform.warps.available = false;
        assertThat(trusted.available()).isFalse();
        assertThat(trusted.list()).isEmpty();
        assertThat(code(trusted.go(builder.id(), "spawn").join())).isEqualTo("Warps.Unavailable");
        assertThat(code(trusted.set(builder.id(), "new", false).join())).isEqualTo("Warps.Unavailable");
        assertThat(code(trusted.remove("spawn").join())).isEqualTo("Warps.Unavailable");
    }

    // ---- go

    @Test
    void goMovesThePlayerWithHytalesAndControlCoresRights() {
        warp("spawn");
        ok(asBuilder.go(builder.id(), "SPAWN").join());
        assertThat(platform.warps.moved).containsExactly(builder.id() + "->spawn");
    }

    @Test
    void goIsRefusedWithoutHytalesGoPermission() {
        warp("spawn");
        platform.commandPermissions.set(builder.id(), "warp go", false);
        assertThat(code(asBuilder.go(builder.id(), "spawn").join())).isEqualTo("Warps.Forbidden");
        assertThat(platform.warps.moved).isEmpty();
    }

    @Test
    void goIsRefusedWhenHytalesPermissionCannotBeFound() {
        warp("spawn");
        PlayerInfo stranger = platform.players.join("Stranger");
        platform.warps.standing.put(stranger.id(), new double[] {0, 0, 0});
        platform.deniedNodesFor.put(
                stranger.id(),
                FakePlatform.andActionNodes(ADMIN_NODES).stream()
                        .filter(node -> !node.equals("players.teleport"))
                        .toList());
        WarpsApi them = ControlCoreApi.get().world().actingFor(stranger.id()).warps();
        assertThat(code(them.go(stranger.id(), "spawn").join())).isEqualTo("Warps.PermissionUnknown");
        platform.commandPermissions.fails = true;
        platform.commandPermissions.set(builder.id(), "warp go", true);
        assertThat(code(asBuilder.go(builder.id(), "spawn").join())).isEqualTo("Warps.PermissionUnknown");
        assertThat(platform.warps.moved).isEmpty();
    }

    @Test
    void movingYourselfNeedsOnlyHytalesPermissionNotTheTeleportRight() {
        warp("spawn");
        WarpsApi them = ControlCoreApi.get().world().actingFor(noTeleport.id()).warps();
        ok(them.go(noTeleport.id(), "spawn").join());
        assertThat(platform.warps.moved).containsExactly(noTeleport.id() + "->spawn");
    }

    @Test
    void movingAnotherPlayerNeedsControlCoresTeleportRightAsWell() {
        warp("spawn");
        WarpsApi them = ControlCoreApi.get().world().actingFor(noTeleport.id()).warps();
        assertThat(code(them.go(other.id(), "spawn").join())).isEqualTo("Players.Forbidden");
        assertThat(platform.warps.moved).isEmpty();
    }

    @Test
    void withoutHytalesPermissionNeitherMovingYourselfNorAnotherIsAllowed() {
        warp("spawn");
        platform.commandPermissions.set(noTeleport.id(), "warp go", false);
        WarpsApi them = ControlCoreApi.get().world().actingFor(noTeleport.id()).warps();
        assertThat(code(them.go(noTeleport.id(), "spawn").join())).isEqualTo("Warps.Forbidden");
        assertThat(code(them.go(other.id(), "spawn").join())).isEqualTo("Warps.Forbidden");
        assertThat(platform.warps.moved).isEmpty();
    }

    @Test
    void goAsksNoModTeleportGuard() {
        warp("spawn");
        boolean[] asked = {false};
        ControlCoreApi.get().teleportRequests().guard("mymod", (traveller, who, from, to) -> {
            asked[0] = true;
            return false;
        });
        ok(asBuilder.go(builder.id(), "spawn").join());
        assertThat(asked[0]).isFalse();
    }

    @Test
    void goRefusesMovingAnAdminForAPlayerWhoIsNotOne() {
        warp("spawn");
        assertThat(code(asBuilder.go(admin.id(), "spawn").join())).isEqualTo("Players.ProtectedAdmin");
        assertThat(platform.warps.moved).isEmpty();
    }

    @Test
    void goMovesAnotherPlayerWhoIsNotProtected() {
        warp("spawn");
        ok(asBuilder.go(other.id(), "spawn").join());
        assertThat(platform.warps.moved).containsExactly(other.id() + "->spawn");
    }

    @Test
    void goWithAnUnknownWarpOrALeftPlayerSaysSo() {
        assertThat(code(asBuilder.go(builder.id(), "nowhere").join())).isEqualTo("Warps.Unknown");
        warp("spawn");
        platform.players.leave(other);
        assertThat(code(trusted.go(other.id(), "spawn").join())).isEqualTo("Players.NotOnline");
    }

    @Test
    void goTellsWhenHytaleCouldNotMoveThePlayer() {
        warp("spawn");
        platform.warps.goFails = true;
        assertThat(code(asBuilder.go(builder.id(), "spawn").join())).isEqualTo("Warps.Failed");
    }

    // ---- set

    @Test
    void setSavesAWarpWhereThePlayerStandsAndWritesHistory() {
        Result<String> done = asBuilder.set(builder.id(), "Arena", false).join();
        assertThat(done.value()).isEqualTo("Arena");
        assertThat(platform.warps.warps.get("arena").creator()).isEqualTo("Builder");
        assertThat(platform.warps.asked).isEmpty();
        ChangeRecord record = last();
        assertThat(record.kind()).isEqualTo(Kind.WARP);
        assertThat(record.target()).isEqualTo("Arena");
        assertThat(record.oldValue()).isEmpty();
        assertThat(record.newValue())
                .isEqualTo(platform.warps.warps.get("arena").stored());
        assertThat(where(record.newValue())).isEqualTo("default 10, 64, -5");
        assertThat(record.actor().player()).contains(builder.id());
        assertThat(record.source()).isEqualTo(ChangeRecord.Source.API);
    }

    @Test
    void setIsRefusedWithoutHytalesSetPermission() {
        platform.commandPermissions.set(builder.id(), "warp set", false);
        assertThat(code(asBuilder.set(builder.id(), "arena", false).join())).isEqualTo("Warps.Forbidden");
        assertThat(platform.warps.warps).isEmpty();
        assertThat(warpRecords()).isZero();
    }

    @Test
    void setIsRefusedWhenThePermissionCannotBeFound() {
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.set(builder.id(), "arena", false).join())).isEqualTo("Warps.PermissionUnknown");
        assertThat(platform.warps.warps).isEmpty();
    }

    @Test
    void setOnTopOfAWarpIsRefusedUnlessTheCallerSaysReplace() {
        warp("arena");
        assertThat(code(asBuilder.set(builder.id(), "Arena", false).join())).isEqualTo("Warps.Exists");
        assertThat(platform.warps.warps.get("arena").creator()).isEqualTo("Someone");
        assertThat(warpRecords()).isZero();
    }

    @Test
    void aNameInUseWithoutReplaceFiresNoEventAndSaysItExists() {
        warp("arena");
        platform.warps.protectedBy.put("arena", Optional.of("Part of the arena"));
        assertThat(code(asBuilder.set(builder.id(), "arena", false).join())).isEqualTo("Warps.Exists");
        assertThat(platform.warps.asked).isEmpty();
    }

    @Test
    void aNameTakenBetweenTheCheckAndTheSaveIsNotOverwrittenWithoutReplace() {
        platform.warps.beforeKeep = () -> warp("arena");
        assertThat(code(asBuilder.set(builder.id(), "arena", false).join())).isEqualTo("Warps.Exists");
        assertThat(platform.warps.warps.get("arena").creator()).isEqualTo("Someone");
        assertThat(warpRecords()).isZero();
    }

    @Test
    void replacingFiresTheEventFirstThenOverwritesAndRecordsBeforeAndAfter() {
        warp("arena");
        Warps.Warp old = platform.warps.warps.get("arena");
        ok(asBuilder.set(builder.id(), "arena", true).join());
        assertThat(platform.warps.asked).containsExactly("replace:arena");
        assertThat(platform.warps.warps.get("arena").creator()).isEqualTo("Builder");
        ChangeRecord record = last();
        assertThat(record.oldValue()).isEqualTo(old.stored());
        assertThat(record.newValue())
                .isEqualTo(platform.warps.warps.get("arena").stored());
        assertThat(where(record.oldValue())).isEqualTo("default 1, 2, 3");
        assertThat(where(record.newValue())).isEqualTo("default 10, 64, -5");
    }

    @Test
    void historyShowsAWarpAsAPlaceNotAsStoredText() {
        warp("arena");
        ok(asBuilder.set(builder.id(), "arena", true).join());
        HistoryApi.Change change =
                ControlCoreApi.get().history().list(Optional.empty(), "", 1).getFirst();
        assertThat(change.before()).isEqualTo("default 1, 2, 3");
        assertThat(change.after()).isEqualTo("default 10, 64, -5");
        ok(asBuilder.remove("arena").join());
        change = ControlCoreApi.get().history().list(Optional.empty(), "", 1).getFirst();
        assertThat(change.before()).isEqualTo("default 10, 64, -5");
        assertThat(change.after()).isEqualTo("(no warp)");
    }

    private static String where(String stored) {
        return Warps.Warp.parse(stored).orElseThrow().where();
    }

    @Test
    void aWarpAnotherModProtectsIsNotReplaced() {
        warp("arena");
        platform.warps.protectedBy.put("arena", Optional.of("Part of the arena"));
        Result<String> refused = asBuilder.set(builder.id(), "arena", true).join();
        assertThat(code(refused)).isEqualTo("Warps.Protected");
        assertThat(refused.error().description()).contains("Part of the arena");
        assertThat(platform.warps.warps.get("arena").creator()).isEqualTo("Someone");
        assertThat(warpRecords()).isZero();
    }

    @Test
    void aProtectionWithoutAReasonStillProtects() {
        warp("arena");
        platform.warps.protectedBy.put("arena", Optional.empty());
        assertThat(code(trusted.set(builder.id(), "arena", true).join())).isEqualTo("Warps.Protected");
        assertThat(platform.warps.warps.get("arena").creator()).isEqualTo("Someone");
    }

    @Test
    void aNewWarpFiresNoEvent() {
        ok(asBuilder.set(builder.id(), "fresh", true).join());
        assertThat(platform.warps.asked).isEmpty();
    }

    @Test
    void wordsHytalesCommandKeepsAreRefused() {
        for (String word : List.of("go", "LIST", "remove", "reload", "Set")) {
            assertThat(code(asBuilder.set(builder.id(), word, false).join())).isEqualTo("Warps.Reserved");
        }
        assertThat(platform.warps.warps).isEmpty();
    }

    @Test
    void aBlankNameIsRefused() {
        assertThat(code(asBuilder.set(builder.id(), "   ", false).join())).isEqualTo("Warps.BadName");
        assertThat(platform.warps.warps).isEmpty();
    }

    @Test
    void aPlayerCannotSetAWarpAtAnotherPlayersFeet() {
        assertThat(code(asBuilder.set(other.id(), "arena", false).join())).isEqualTo("Warps.Forbidden");
        assertThat(platform.warps.warps).isEmpty();
    }

    @Test
    void aModCanSetAWarpAtAPlayersFeet() {
        ok(trusted.set(other.id(), "arena", false).join());
        assertThat(last().actor().player()).isEmpty();
    }

    @Test
    void setForAPlayerWhoLeftFailsCleanly() {
        platform.warps.standing.remove(other.id());
        assertThat(code(trusted.set(other.id(), "arena", false).join())).isEqualTo("Players.NotOnline");
    }

    // ---- remove

    @Test
    void removeTakesTheWarpAndWritesHistory() {
        warp("arena");
        Warps.Warp old = platform.warps.warps.get("arena");
        assertThat(asBuilder.remove("ARENA").join().value()).isEqualTo("arena");
        assertThat(platform.warps.warps).isEmpty();
        assertThat(platform.warps.asked).containsExactly("remove:arena");
        ChangeRecord record = last();
        assertThat(record.kind()).isEqualTo(Kind.WARP);
        assertThat(record.oldValue()).isEqualTo(old.stored());
        assertThat(where(record.oldValue())).isEqualTo("default 1, 2, 3");
        assertThat(record.newValue()).isEmpty();
        assertThat(record.actor().player()).contains(builder.id());
    }

    @Test
    void removeIsRefusedWithoutHytalesRemovePermission() {
        warp("arena");
        platform.commandPermissions.set(builder.id(), "warp remove", false);
        assertThat(code(asBuilder.remove("arena").join())).isEqualTo("Warps.Forbidden");
        assertThat(platform.warps.warps).hasSize(1);
        assertThat(warpRecords()).isZero();
    }

    @Test
    void removeIsRefusedWhenThePermissionCannotBeFound() {
        warp("arena");
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.remove("arena").join())).isEqualTo("Warps.PermissionUnknown");
        assertThat(platform.warps.warps).hasSize(1);
    }

    @Test
    void aWarpAnotherModProtectsIsNotRemoved() {
        warp("arena");
        platform.warps.protectedBy.put("arena", Optional.of("Part of the arena"));
        assertThat(code(asBuilder.remove("arena").join())).isEqualTo("Warps.Protected");
        assertThat(platform.warps.warps).hasSize(1);
        assertThat(warpRecords()).isZero();
    }

    @Test
    void removingAWarpThatIsNotThereSaysSo() {
        assertThat(code(asBuilder.remove("arena").join())).isEqualTo("Warps.Unknown");
        assertThat(platform.warps.asked).isEmpty();
    }

    // ---- History (the undo is in WarpsUndoRuntimeTest)
}
