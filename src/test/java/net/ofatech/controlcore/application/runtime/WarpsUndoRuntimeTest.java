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

/** CC-121: a warp change made through ControlCore is undone from History, whole, and only while nobody changed it. */
class WarpsUndoRuntimeTest extends RuntimeTestBase {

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

    private static final Warps.Warp ORIGINAL = new Warps.Warp(
            "arena", "default", 1.25, 64.5, -3.75, 0.1f, 0.2f, 0.3f, "Someone", "2026-01-01T00:00:00Z", 7);

    private PlayerInfo admin;
    private PlayerInfo undoer;
    private PlayerInfo noRollback;
    private WarpsApi trusted;
    private HistoryApi undo;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        undoer = platform.players.join("Undoer");
        noRollback = platform.players.join("NoRollback");
        List<String> notAdmin = FakePlatform.andActionNodes(ADMIN_NODES);
        platform.deniedNodesFor.put(
                undoer.id(),
                notAdmin.stream()
                        .filter(node -> !node.equals("history") && !node.equals("history.rollback"))
                        .toList());
        platform.deniedNodesFor.put(noRollback.id(), notAdmin);
        for (PlayerInfo player : List.of(admin, undoer, noRollback)) {
            platform.connectedPublisher.publish(new PlayerJoined(player));
            platform.commandPermissions.grantWarps(player.id());
            platform.warps.standing.put(player.id(), new double[] {10, 64, -5});
        }
        trusted = ControlCoreApi.get().world().warps();
        undo = ControlCoreApi.get().history().actingFor(undoer.id());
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

    private long records() {
        return platform.changeLog.records.size();
    }

    private HistoryApi.Change shown(long id) {
        return ControlCoreApi.get().history().list(Optional.empty(), "", 0).stream()
                .filter(change -> change.id() == id)
                .findFirst()
                .orElseThrow();
    }

    // ---- the whole old state comes back

    @Test
    void aRemovedWarpComesBackWithEveryFieldHytaleKeeps() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.remove("arena").join());
        ok(undo.rollback(last().id()));
        assertThat(platform.warps.warps.get("arena")).isEqualTo(ORIGINAL);
    }

    @Test
    void aMovedWarpGoesBackToTheOldOneWhole() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.set(admin.id(), "arena", true).join());
        assertThat(platform.warps.warps.get("arena")).isNotEqualTo(ORIGINAL);
        ok(undo.rollback(last().id()));
        assertThat(platform.warps.warps.get("arena")).isEqualTo(ORIGINAL);
    }

    @Test
    void aNewWarpIsTakenAwayAgain() {
        ok(trusted.set(admin.id(), "arena", false).join());
        ok(undo.rollback(last().id()));
        assertThat(platform.warps.warps).isEmpty();
    }

    @Test
    void historyShowsThePlaceAndNotTheStoredText() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.remove("arena").join());
        HistoryApi.Change change = shown(last().id());
        assertThat(change.before()).isEqualTo("default 1, 65, -4");
        assertThat(change.canRollback()).isTrue();
    }

    // ---- changed again since

    @Test
    void aWarpSetAgainThroughControlCoreIsNotOverwritten() {
        ok(trusted.set(admin.id(), "arena", false).join());
        long first = last().id();
        platform.warps.standing.put(admin.id(), new double[] {99, 70, 99});
        ok(trusted.set(admin.id(), "arena", true).join());
        Warps.Warp newer = platform.warps.warps.get("arena");
        long before = records();
        assertThat(code(undo.rollback(first))).isEqualTo("History.Changed");
        assertThat(platform.warps.warps.get("arena")).isEqualTo(newer);
        assertThat(records()).isEqualTo(before);
    }

    @Test
    void aWarpMovedByHytalesOwnCommandIsNotOverwritten() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.set(admin.id(), "arena", true).join());
        Warps.Warp theirs = new Warps.Warp("arena", "default", 7, 7, 7, "Hytale");
        platform.warps.warps.put("arena", theirs);
        assertThat(code(undo.rollback(last().id()))).isEqualTo("History.Changed");
        assertThat(platform.warps.warps.get("arena")).isEqualTo(theirs);
    }

    @Test
    void aWarpRemovedByHytalesOwnCommandIsNotPutBack() {
        ok(trusted.set(admin.id(), "arena", false).join());
        platform.warps.warps.clear();
        assertThat(code(undo.rollback(last().id()))).isEqualTo("History.Changed");
        assertThat(platform.warps.warps).isEmpty();
    }

    @Test
    void aWarpSetAgainUnderTheNameAfterItsRemovalIsNotOverwritten() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.remove("arena").join());
        Warps.Warp theirs = new Warps.Warp("arena", "default", 7, 7, 7, "Hytale");
        platform.warps.warps.put("arena", theirs);
        assertThat(code(undo.rollback(last().id()))).isEqualTo("History.Changed");
        assertThat(platform.warps.warps.get("arena")).isEqualTo(theirs);
    }

    @Test
    void aChangeBetweenTheLookAndThePutIsNotOverwrittenEither() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.remove("arena").join());
        Warps.Warp theirs = new Warps.Warp("arena", "default", 7, 7, 7, "Hytale");
        platform.warps.beforeRestore = () -> platform.warps.warps.put("arena", theirs);
        assertThat(code(undo.rollback(last().id()))).isEqualTo("History.Changed");
        assertThat(platform.warps.warps.get("arena")).isEqualTo(theirs);
    }

    @Test
    void aWarpChangedSinceIsRefusedBeforeAnyOtherModIsAskedAboutIt() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.set(admin.id(), "arena", true).join());
        Warps.Warp theirs = new Warps.Warp("arena", "default", 7, 7, 7, "Hytale");
        platform.warps.warps.put("arena", theirs);
        platform.warps.protectedBy.put("arena", Optional.empty());
        platform.warps.asked.clear();
        assertThat(code(undo.rollback(last().id()))).isEqualTo("History.Changed");
        assertThat(platform.warps.asked).isEmpty();
        assertThat(platform.warps.warps.get("arena")).isEqualTo(theirs);
    }

    // ---- Hytale fails in the middle

    @Test
    void anUndoThatFailsWhilePuttingTheOldWarpInLeavesTheWarpFromBeforeAndRecordsNothing() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.set(admin.id(), "arena", true).join());
        Warps.Warp moved = platform.warps.warps.get("arena");
        long id = last().id();
        long before = records();
        platform.warps.failAdd = true;
        Result<?> undone = undo.rollback(id);
        assertThat(code(undone)).isEqualTo("Warps.UndoFailed");
        assertThat(platform.warps.warps.get("arena")).isEqualTo(moved);
        assertThat(records()).isEqualTo(before);
        assertThat(shown(id).rolledBack()).isFalse();
        assertThat(shown(id).canRollback()).isTrue();
        platform.warps.failAdd = false;
        ok(undo.rollback(id));
        assertThat(platform.warps.warps.get("arena")).isEqualTo(ORIGINAL);
    }

    @Test
    void anUndoThatCannotBuildTheOldWarpRemovesNothing() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.set(admin.id(), "arena", true).join());
        Warps.Warp moved = platform.warps.warps.get("arena");
        platform.warps.restored.clear();
        platform.warps.failBuild = true;
        assertThat(code(undo.rollback(last().id()))).isEqualTo("Warps.UndoFailed");
        assertThat(platform.warps.warps.get("arena")).isEqualTo(moved);
        assertThat(platform.warps.restored).isEmpty();
    }

    // ---- who may

    @Test
    void historysRollbackRightIsNeeded() {
        ok(trusted.set(admin.id(), "arena", false).join());
        HistoryApi them = ControlCoreApi.get().history().actingFor(noRollback.id());
        assertThat(code(them.rollback(last().id()))).isEqualTo("History.Forbidden");
        assertThat(platform.warps.warps).hasSize(1);
    }

    @Test
    void hytalesWarpSetIsNeededToPutAWarpBack() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.remove("arena").join());
        platform.commandPermissions.set(undoer.id(), "warp set", false);
        assertThat(code(undo.rollback(last().id()))).isEqualTo("Warps.Forbidden");
        assertThat(platform.warps.warps).isEmpty();
    }

    @Test
    void hytalesWarpRemoveIsNeededToTakeANewWarpAway() {
        ok(trusted.set(admin.id(), "arena", false).join());
        platform.commandPermissions.set(undoer.id(), "warp remove", false);
        assertThat(code(undo.rollback(last().id()))).isEqualTo("Warps.Forbidden");
        assertThat(platform.warps.warps).hasSize(1);
    }

    @Test
    void takingANewWarpAwayDoesNotNeedWarpSet() {
        ok(trusted.set(admin.id(), "arena", false).join());
        platform.commandPermissions.set(undoer.id(), "warp set", false);
        ok(undo.rollback(last().id()));
        assertThat(platform.warps.warps).isEmpty();
    }

    @Test
    void aPermissionThatCannotBeResolvedRefuses() {
        ok(trusted.set(admin.id(), "arena", false).join());
        platform.commandPermissions.fails = true;
        assertThat(code(undo.rollback(last().id()))).isEqualTo("Warps.PermissionUnknown");
        assertThat(platform.warps.warps).hasSize(1);
    }

    @Test
    void aCommandHytaleDoesNotKnowForThePlayerRefuses() {
        ok(trusted.set(admin.id(), "arena", false).join());
        PlayerInfo stranger = platform.players.join("Stranger");
        platform.deniedNodesFor.put(
                stranger.id(),
                FakePlatform.andActionNodes(ADMIN_NODES).stream()
                        .filter(node -> !node.equals("history") && !node.equals("history.rollback"))
                        .toList());
        HistoryApi them = ControlCoreApi.get().history().actingFor(stranger.id());
        assertThat(code(them.rollback(last().id()))).isEqualTo("Warps.PermissionUnknown");
        assertThat(platform.warps.warps).hasSize(1);
    }

    @Test
    void bothRightsAreAskedAgainAtThePress() {
        ok(trusted.set(admin.id(), "arena", false).join());
        long id = last().id();
        assertThat(shown(id).canRollback()).isTrue();
        platform.commandPermissions.set(undoer.id(), "warp remove", false);
        assertThat(code(undo.rollback(id))).isEqualTo("Warps.Forbidden");
        platform.commandPermissions.set(undoer.id(), "warp remove", true);
        platform.deniedNodesFor.put(undoer.id(), FakePlatform.andActionNodes(ADMIN_NODES));
        assertThat(code(undo.rollback(id))).isEqualTo("History.Forbidden");
        assertThat(platform.warps.warps).hasSize(1);
    }

    @Test
    void aModWithoutAPlayerMayUndoAsTheScreenWould() {
        ok(trusted.set(admin.id(), "arena", false).join());
        ok(ControlCoreApi.get().history().rollback(last().id()));
        assertThat(platform.warps.warps).isEmpty();
    }

    // ---- recorded, with who

    @Test
    void theUndoIsRecordedWithWhoDidIt() {
        ok(trusted.set(admin.id(), "arena", false).join());
        long id = last().id();
        String before = last().newValue();
        ok(undo.rollback(id));
        ChangeRecord record = last();
        assertThat(record.kind()).isEqualTo(Kind.WARP);
        assertThat(record.isRollback()).isTrue();
        assertThat(record.actor().player()).contains(undoer.id());
        assertThat(record.oldValue()).isEqualTo(before);
        assertThat(record.newValue()).isEmpty();
        assertThat(shown(id).rolledBack()).isTrue();
        assertThat(code(undo.rollback(id))).isEqualTo("History.AlreadyRolledBack");
    }

    // ---- the world

    @Test
    void aWarpIsNotPutBackIntoAWorldThatIsNotThereAndSaysWhy() {
        Warps.Warp far = new Warps.Warp("far", "nether", 1, 2, 3, "Someone");
        platform.warps.warps.put("far", far);
        ok(trusted.remove("far").join());
        platform.warps.worlds.remove("nether");
        Result<?> undone = undo.rollback(last().id());
        assertThat(code(undone)).isEqualTo("Warps.WorldGone");
        assertThat(undone.error().description()).contains("nether");
        assertThat(platform.warps.warps).isEmpty();
    }

    // ---- other mods' protection

    @Test
    void anotherModsProtectionStopsTakingANewWarpAway() {
        ok(trusted.set(admin.id(), "arena", false).join());
        platform.warps.protectedBy.put("arena", Optional.of("Part of the arena"));
        assertThat(code(undo.rollback(last().id()))).isEqualTo("Warps.Protected");
        assertThat(platform.warps.asked).contains("remove:arena");
        assertThat(platform.warps.warps).hasSize(1);
    }

    @Test
    void anotherModsProtectionStopsGoingBackOverAReplacedWarp() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.set(admin.id(), "arena", true).join());
        platform.warps.asked.clear();
        platform.warps.protectedBy.put("arena", Optional.empty());
        assertThat(code(undo.rollback(last().id()))).isEqualTo("Warps.Protected");
        assertThat(platform.warps.asked).containsExactly("replace:arena");
        assertThat(platform.warps.warps.get("arena")).isNotEqualTo(ORIGINAL);
    }

    @Test
    void theUndoAsksTheOtherModsExactlyWhatTheChangeItUndoesAsked() {
        platform.warps.warps.put("arena", ORIGINAL);
        platform.warps.warps.put("pit", new Warps.Warp("pit", "default", 4, 5, 6, "Someone"));
        // set over an existing warp asks "replace"; its undo asks the same
        platform.warps.asked.clear();
        ok(trusted.set(admin.id(), "arena", true).join());
        List<String> asked = List.copyOf(platform.warps.asked);
        platform.warps.asked.clear();
        ok(undo.rollback(last().id()));
        assertThat(platform.warps.asked).isEqualTo(asked).containsExactly("replace:arena");
        // remove asks "remove"; its undo (a new warp put back) asks nobody, as set of a new warp does
        platform.warps.asked.clear();
        ok(trusted.remove("pit").join());
        assertThat(platform.warps.asked).containsExactly("remove:pit");
        platform.warps.asked.clear();
        ok(undo.rollback(last().id()));
        assertThat(platform.warps.asked).isEmpty();
        platform.warps.asked.clear();
        ok(trusted.set(admin.id(), "fresh", false).join());
        assertThat(platform.warps.asked).isEmpty();
        // a new warp taken away again asks what remove asks
        ok(undo.rollback(last().id()));
        assertThat(platform.warps.asked).containsExactly("remove:fresh");
    }

    @Test
    void puttingARemovedWarpBackAsksNobodyAsHytalesSetOfANewWarpDoesNot() {
        platform.warps.warps.put("arena", ORIGINAL);
        ok(trusted.remove("arena").join());
        platform.warps.asked.clear();
        ok(undo.rollback(last().id()));
        assertThat(platform.warps.asked).isEmpty();
    }
}
