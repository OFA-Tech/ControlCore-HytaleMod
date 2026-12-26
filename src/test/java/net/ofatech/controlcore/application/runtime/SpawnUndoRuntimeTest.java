package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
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

/**
 * CC-121: a spawn change made through ControlCore is undone from History: the world's old provider comes back whole,
 * the default stays the default, and nothing newer is overwritten.
 */
class SpawnUndoRuntimeTest extends RuntimeTestBase {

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

    /** A provider with several points that ControlCore's own Set here could not make. */
    private static final String MANY = "{\"Type\":\"Individual\",\"Points\":3}";

    private PlayerInfo admin;
    private PlayerInfo undoer;
    private PlayerInfo noRollback;
    private SpawnApi trusted;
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
            platform.commandPermissions.grantSpawn(player.id());
            platform.spawns.standing.put(player.id(), new double[] {10, 64, -5});
            platform.spawns.inWorld.put(player.id(), "default");
            platform.tuning.worlds.put(player.id(), "default");
        }
        platform.spawns.spawns.put("default", new Spawns.Spawn("default", 1, 1, 2, 3));
        platform.spawns.spawns.put("nether", new Spawns.Spawn("nether", 1, 100, 50, 100));
        trusted = ControlCoreApi.get().world().spawn();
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

    /** The world already has an own provider with several points, as a world made by another mod may. */
    private void manyPoints() {
        platform.spawns.providers.put("default", MANY);
        platform.spawns.spawns.put("default", new Spawns.Spawn("default", 3, 1, 2, 3));
    }

    // ---- the whole old state comes back

    @Test
    void aSpawnSetOverTheDefaultGoesBackToTheDefaultNotToAPoint() {
        platform.spawns.defaults.put("default", new Spawns.Spawn("default", 1, 0, 70, 0));
        ok(trusted.set(admin.id()).join());
        assertThat(platform.spawns.providers).containsKey("default");
        ok(undo.rollback(last().id()));
        assertThat(platform.spawns.providers).doesNotContainKey("default");
        assertThat(platform.spawns.restored).containsExactly("");
        assertThat(platform.spawns.spawns.get("default").y()).isEqualTo(70);
    }

    @Test
    void aSpawnSetOverAProviderWithSeveralPointsBringsThatProviderBackWhole() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        assertThat(platform.spawns.providers.get("default")).isNotEqualTo(MANY);
        ok(undo.rollback(last().id()));
        assertThat(platform.spawns.providers.get("default")).isEqualTo(MANY);
        assertThat(platform.spawns.spawns.get("default").points()).isEqualTo(3);
    }

    @Test
    void aResetOfAnOwnSpawnBringsTheOwnSpawnBack() {
        manyPoints();
        ok(trusted.reset("default").join());
        assertThat(platform.spawns.providers).doesNotContainKey("default");
        ok(undo.rollback(last().id()));
        assertThat(platform.spawns.providers.get("default")).isEqualTo(MANY);
    }

    @Test
    void theUndoTellsHytaleTheConfigChangedSoItIsSaved() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        platform.spawns.markedChanged.clear();
        ok(undo.rollback(last().id()));
        assertThat(platform.spawns.markedChanged).containsExactly("default");
    }

    @Test
    void historyShowsTheDefaultAsTheDefaultAndAProviderAsItsPlace() {
        manyPoints();
        ok(trusted.reset("default").join());
        HistoryApi.Change change = shown(last().id());
        assertThat(change.before()).isEqualTo("1, 2, 3 (3 points)");
        assertThat(change.after()).isEqualTo("(default)");
        assertThat(change.canRollback()).isTrue();
    }

    // ---- changed again since

    @Test
    void aSpawnChangedAgainThroughControlCoreIsNotOverwritten() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long first = last().id();
        platform.spawns.standing.put(admin.id(), new double[] {50, 60, 70});
        ok(trusted.set(admin.id()).join());
        String newer = platform.spawns.providers.get("default");
        long before = records();
        assertThat(code(undo.rollback(first))).isEqualTo("History.Changed");
        assertThat(platform.spawns.providers.get("default")).isEqualTo(newer);
        assertThat(records()).isEqualTo(before);
        assertThat(shown(first).rolledBack()).isFalse();
    }

    @Test
    void aSpawnChangedByHytalesOwnCommandIsNotOverwritten() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        platform.spawns.providers.put("default", "G:9,9,9");
        long before = records();
        assertThat(code(undo.rollback(id))).isEqualTo("History.Changed");
        assertThat(platform.spawns.providers.get("default")).isEqualTo("G:9,9,9");
        assertThat(records()).isEqualTo(before);
    }

    @Test
    void aSpawnClearedByHytalesOwnCommandIsNotOverwrittenEither() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        platform.spawns.providers.remove("default");
        assertThat(code(undo.rollback(id))).isEqualTo("History.Changed");
        assertThat(platform.spawns.providers).doesNotContainKey("default");
    }

    @Test
    void aChangeInTheGapBetweenTheLookAndTheSwapIsNotOverwritten() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        platform.spawns.beforeRestore = () -> platform.spawns.providers.put("default", "G:7,7,7");
        long before = records();
        assertThat(code(undo.rollback(id))).isEqualTo("History.Changed");
        assertThat(platform.spawns.providers.get("default")).isEqualTo("G:7,7,7");
        assertThat(records()).isEqualTo(before);
    }

    @Test
    void theNewerChangeIsRolledBackFirstAndThenTheOlderOne() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long first = last().id();
        platform.spawns.standing.put(admin.id(), new double[] {50, 60, 70});
        ok(trusted.set(admin.id()).join());
        long second = last().id();
        ok(undo.rollback(second));
        ok(undo.rollback(first));
        assertThat(platform.spawns.providers.get("default")).isEqualTo(MANY);
    }

    // ---- the caller is never held by a slow world

    private void releaseTheWorld() {
        platform.spawns.hold = false;
        platform.spawns.held.forEach(Runnable::run);
        platform.spawns.held.clear();
    }

    @Test
    void theApiUndoLaterNeverHoldsTheCallingThreadWhileTheWorldIsSlow() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        long before = records();
        platform.spawns.hold = true;
        try {
            var called = java.util.concurrent.CompletableFuture.supplyAsync(() -> undo.rollbackLater(id));
            assertThat(called).succeedsWithin(java.time.Duration.ofSeconds(2));
            var answer = called.join().toCompletableFuture();
            assertThat(answer).isNotDone();
            assertThat(records()).isEqualTo(before);
            releaseTheWorld();
            assertThat(answer).succeedsWithin(java.time.Duration.ofSeconds(2));
            ok(answer.join());
            assertThat(platform.spawns.providers.get("default")).isEqualTo(MANY);
            assertThat(records()).isEqualTo(before + 1);
            assertThat(last().actor().player()).contains(undoer.id());
        } finally {
            releaseTheWorld();
        }
    }

    @Test
    void thePageUndoNeverHoldsTheCallingThreadEitherAndTheListenerOfTheRecordCannotFreezeIt() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        // the record is written later, as a listener on the History event would make it
        platform.scheduler.holdApart = true;
        var view = ControlCoreApi.get().history().actingFor(undoer.id());
        var called = java.util.concurrent.CompletableFuture.supplyAsync(() -> view.rollbackLater(id));
        try {
            assertThat(called).succeedsWithin(java.time.Duration.ofSeconds(2));
            assertThat(called.join().toCompletableFuture()).isNotDone();
        } finally {
            platform.scheduler.holdApart = false;
            platform.scheduler.held.forEach(Runnable::run);
            platform.scheduler.held.clear();
        }
        assertThat(called.join().toCompletableFuture()).succeedsWithin(java.time.Duration.ofSeconds(2));
    }

    @Test
    void theBlockingUndoGivesUpWaitingForASlowWorldAndTheUndoIsStillRecordedWhenItIsDone() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        long before = records();
        platform.spawns.hold = true;
        var editor = service(net.ofatech.controlcore.application.history.HistoryEditor.class);
        editor.waitAtMost(java.time.Duration.ofMillis(100));
        try {
            var called = java.util.concurrent.CompletableFuture.supplyAsync(() -> undo.rollback(id));
            assertThat(called).succeedsWithin(java.time.Duration.ofSeconds(5));
            assertThat(code(called.join())).isEqualTo("History.UndoSlow");
            assertThat(records()).isEqualTo(before);
        } finally {
            editor.waitAtMost(java.time.Duration.ofSeconds(30));
            releaseTheWorld();
        }
        assertThat(records()).isEqualTo(before + 1);
        assertThat(shown(id).rolledBack()).isTrue();
    }

    @Test
    void aSecondUndoOfTheSameEntryWhileTheWorldIsStillAnsweringIsRefusedAndOnlyOneIsRecorded() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        long before = records();
        platform.spawns.hold = true;
        try {
            var first = undo.rollbackLater(id).toCompletableFuture();
            var second = undo.rollbackLater(id).toCompletableFuture();
            assertThat(second).isDone();
            assertThat(code(second.join())).isEqualTo("History.Busy");
            releaseTheWorld();
            ok(first.join());
        } finally {
            releaseTheWorld();
        }
        assertThat(records()).isEqualTo(before + 1);
        assertThat(platform.spawns.providers.get("default")).isEqualTo(MANY);
        assertThat(code(undo.rollbackLater(id).toCompletableFuture().join())).isEqualTo("History.AlreadyRolledBack");
    }

    @Test
    void aRefusedUndoFreesTheEntryForAnotherTry() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        platform.spawns.restoreFails = true;
        assertThat(undo.rollbackLater(id).toCompletableFuture().join().isSuccess())
                .isFalse();
        platform.spawns.restoreFails = false;

        ok(undo.rollbackLater(id).toCompletableFuture().join());
    }

    // ---- who may

    @Test
    void anUndoNeedsHistorysRollbackRight() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        long before = records();
        HistoryApi without = ControlCoreApi.get().history().actingFor(noRollback.id());
        assertThat(without.rollback(id).isFailure()).isTrue();
        assertThat(platform.spawns.providers.get("default")).isNotEqualTo(MANY);
        assertThat(records()).isEqualTo(before);
    }

    @Test
    void anUndoToAProviderNeedsHytalesSpawnSetPermissionAskedAgainAtThePress() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        platform.commandPermissions.set(undoer.id(), "spawn set", false);
        long before = records();
        assertThat(code(undo.rollback(id))).isEqualTo("Spawn.Forbidden");
        assertThat(records()).isEqualTo(before);
        platform.commandPermissions.set(undoer.id(), "spawn set", true);
        ok(undo.rollback(id));
    }

    @Test
    void anUndoToTheDefaultNeedsHytalesDefaultPermissionAndNotTheSetOne() {
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        platform.commandPermissions.set(undoer.id(), "spawn set default", false);
        assertThat(code(undo.rollback(id))).isEqualTo("Spawn.Forbidden");
        assertThat(platform.spawns.providers).containsKey("default");
        platform.commandPermissions.set(undoer.id(), "spawn set default", true);
        platform.commandPermissions.set(undoer.id(), "spawn set", false);
        ok(undo.rollback(id));
        assertThat(platform.spawns.providers).doesNotContainKey("default");
    }

    @Test
    void aPermissionThatCannotBeResolvedRefusesTheUndo() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        platform.commandPermissions.fails = true;
        assertThat(code(undo.rollback(id))).isEqualTo("Spawn.PermissionUnknown");
        assertThat(platform.spawns.providers.get("default")).isNotEqualTo(MANY);
        assertThat(shown(id).rolledBack()).isFalse();
    }

    @Test
    void aModOrTheConsoleWithoutActingForMayUndo() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        ok(ControlCoreApi.get().history().rollback(last().id()));
        assertThat(platform.spawns.providers.get("default")).isEqualTo(MANY);
        assertThat(last().actor().player()).isEmpty();
    }

    // ---- the undo is recorded

    @Test
    void theUndoIsRecordedWithWhoDidItAndTheEntryIsMarkedUndone() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        long before = records();
        ok(undo.rollback(id));
        assertThat(records()).isEqualTo(before + 1);
        ChangeRecord record = last();
        assertThat(record.kind()).isEqualTo(Kind.SPAWN);
        assertThat(record.target()).isEqualTo("default");
        assertThat(record.isRollback()).isTrue();
        assertThat(record.actor().player()).contains(undoer.id());
        assertThat(shown(id).rolledBack()).isTrue();
        assertThat(shown(id).canRollback()).isFalse();
        assertThat(code(undo.rollback(id))).isEqualTo("History.AlreadyRolledBack");
    }

    @Test
    void theUndoOfTheUndoPutsTheChangeBackBecauseItHoldsTheSameWholeState() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        String set = platform.spawns.providers.get("default");
        ok(undo.rollback(last().id()));
        ok(undo.rollback(last().id()));
        assertThat(platform.spawns.providers.get("default")).isEqualTo(set);
    }

    // ---- a world or Hytale's plugin that is gone, or Hytale failing

    @Test
    void aWorldThatIsGoneIsRefusedWithTheWorldsName() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        platform.spawns.spawns.remove("default");
        Result<?> undone = undo.rollback(id);
        assertThat(code(undone)).isEqualTo("Spawn.UnknownWorld");
        assertThat(undone.error().description()).contains("default");
        assertThat(shown(id).rolledBack()).isFalse();
    }

    @Test
    void aWorldThatIsNotThereIsNeverAskedToPutAnythingBack() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        platform.spawns.spawns.remove("default");
        int[] asked = {0};
        platform.spawns.beforeRestore = () -> asked[0]++;
        assertThat(code(undo.rollback(id))).isEqualTo("Spawn.UnknownWorld");
        assertThat(asked[0]).isZero();
    }

    @Test
    void aWorldThatGoesAwayWhileTheUndoIsOnItsWayIsRefusedAndNothingIsRecorded() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        long id = last().id();
        long before = records();
        platform.spawns.beforeRestore = () -> platform.spawns.spawns.remove("default");
        Result<?> undone = undo.rollback(id);
        assertThat(code(undone)).isEqualTo("Spawn.UnknownWorld");
        assertThat(undone.error().description()).contains("default");
        assertThat(records()).isEqualTo(before);
        assertThat(shown(id).rolledBack()).isFalse();
    }

    @Test
    void anOldProviderThatCannotBeReadBackChangesNothingAndRecordsNothing() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        String set = platform.spawns.providers.get("default");
        long id = last().id();
        long before = records();
        platform.spawns.unreadable = true;
        assertThat(code(undo.rollback(id))).isEqualTo("Spawn.UndoFailed");
        assertThat(platform.spawns.providers.get("default")).isEqualTo(set);
        assertThat(records()).isEqualTo(before);
        assertThat(shown(id).rolledBack()).isFalse();
        platform.spawns.unreadable = false;
        ok(undo.rollback(id));
    }

    @Test
    void whenHytalesSpawnPluginIsOffTheUndoSaysSo() {
        manyPoints();
        ok(trusted.set(admin.id()).join());
        platform.spawns.available = false;
        assertThat(code(undo.rollback(last().id()))).isEqualTo("Spawn.Unavailable");
    }
}
