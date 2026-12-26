package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.Test;

/**
 * CC-121: an entry written before History kept the whole old state, or one that is damaged, offers no undo and says
 * why. Seeded before the start, as a log read from disk would be.
 */
class WorldUndoOldEntriesRuntimeTest extends RuntimeTestBase {

    private void seed(long id, Kind kind, String target, String before, String after) {
        platform.changeLog.records.add(new ChangeRecord(
                id,
                platform.clock.now(),
                Actor.console("Console"),
                ChangeRecord.Source.API,
                kind,
                target,
                before,
                after,
                false,
                0));
    }

    private HistoryApi history() {
        runtime.setup();
        runtime.start();
        return ControlCoreApi.get().history();
    }

    private static HistoryApi.Change shown(HistoryApi history, long id) {
        return history.list(Optional.empty(), "", 0).stream()
                .filter(change -> change.id() == id)
                .findFirst()
                .orElseThrow();
    }

    private static String code(Result<?> result) {
        assertThat(result.isFailure()).as("%s", result).isTrue();
        return result.error().code();
    }

    // ---- warps

    @Test
    void aWarpEntryFromBeforeTheWholeWarpWasKeptOffersNoUndoAndSaysWhy() {
        seed(900, Kind.WARP, "arena", "default 1, 2, 3", "");
        HistoryApi history = history();
        long before = platform.changeLog.records.size();
        assertThat(shown(history, 900).canRollback()).isFalse();
        Result<?> undone = history.rollback(900);
        assertThat(code(undone)).isEqualTo("History.NoUndo");
        assertThat(undone.error().description()).contains("does not hold enough");
        assertThat(platform.warps.warps).isEmpty();
        assertThat(platform.changeLog.records).hasSize((int) before);
    }

    @Test
    void aDamagedWarpEntryOffersNoUndo() {
        seed(901, Kind.WARP, "arena", "W1|=arena|nonsense", "");
        HistoryApi history = history();
        assertThat(shown(history, 901).canRollback()).isFalse();
        assertThat(code(history.rollback(901))).isEqualTo("History.NoUndo");
    }

    @Test
    void aWarpEntryWhoseCreationDateDoesNotParseOffersNoUndo() {
        String bad = new net.ofatech.controlcore.domain.ports.game.Warps.Warp(
                        "arena", "default", 1, 2, 3, 0f, 0f, 0f, "Someone", "last tuesday", 1)
                .stored();
        seed(903, Kind.WARP, "arena", bad, "");
        HistoryApi history = history();
        assertThat(shown(history, 903).canRollback()).isFalse();
        assertThat(code(history.rollback(903))).isEqualTo("History.NoUndo");
    }

    // ---- spawn

    @Test
    void aSpawnEntryFromBeforeTheWholeProviderWasKeptOffersNoUndoAndSaysWhy() {
        seed(910, Kind.SPAWN, "default", "1, 2, 3", "10, 64, -5");
        HistoryApi history = history();
        long before = platform.changeLog.records.size();
        assertThat(shown(history, 910).canRollback()).isFalse();
        Result<?> undone = history.rollback(910);
        assertThat(code(undone)).isEqualTo("History.NoUndo");
        assertThat(undone.error().description()).contains("does not hold enough");
        assertThat(platform.changeLog.records).hasSize((int) before);
    }

    @Test
    void anOldResetEntryWithAnEmptyAfterOffersNoUndo() {
        seed(911, Kind.SPAWN, "default", "1, 2, 3 (3 points)", "");
        HistoryApi history = history();
        assertThat(shown(history, 911).canRollback()).isFalse();
        assertThat(code(history.rollback(911))).isEqualTo("History.NoUndo");
    }

    @Test
    void aDamagedSpawnEntryOffersNoUndo() {
        seed(912, Kind.SPAWN, "default", "S1|1%2C+2|=", "S1|x|~");
        HistoryApi history = history();
        assertThat(shown(history, 912).canRollback()).isFalse();
        assertThat(code(history.rollback(912))).isEqualTo("History.NoUndo");
    }

    @Test
    void anEntryThatOffersNoUndoSaysWhyOnTheScreenRowAndOneThatDoesSaysNothing() {
        seed(913, Kind.SPAWN, "default", "1, 2, 3", "10, 64, -5");
        seed(914, Kind.WARP, "arena", "default 1, 2, 3", "");
        history();
        var admin = platform.players.join("Admin");
        platform.commands.run(COMMAND, admin, java.util.Map.of());
        var rows = platform.controlPanel.lastContent.history().orElseThrow().entries();
        var spawn = rows.stream().filter(row -> row.id() == 913).findFirst().orElseThrow();
        var warp = rows.stream().filter(row -> row.id() == 914).findFirst().orElseThrow();
        assertThat(spawn.canRollback()).isFalse();
        assertThat(spawn.noUndoWhy()).isEqualTo("No undo: recorded before the whole old state was kept");
        assertThat(warp.noUndoWhy()).isEqualTo(spawn.noUndoWhy());
        platform.commands.run("cc-set", admin, java.util.Map.of("id", "controlcore:welcome-message", "value", "Hi"));
        platform.commands.run(COMMAND, admin, java.util.Map.of());
        var fine = platform.controlPanel
                .lastContent
                .history()
                .orElseThrow()
                .entries()
                .getFirst();
        assertThat(fine.canRollback()).isTrue();
        assertThat(fine.noUndoWhy()).isEmpty();
    }

    // ---- weather

    @Test
    void aDamagedWeatherEntryOffersNoUndoAndSaysWhy() {
        seed(920, Kind.WEATHER, "moon", "Zone1_Rain", "Zone3_Storm|Zone3_Storm");
        HistoryApi history = history();
        long before = platform.changeLog.records.size();
        assertThat(shown(history, 920).canRollback()).isFalse();
        Result<?> undone = history.rollback(920);
        assertThat(code(undone)).isEqualTo("History.NoUndo");
        assertThat(undone.error().description()).contains("does not hold enough");
        assertThat(platform.changeLog.records).hasSize((int) before);
    }

    @Test
    void aWeatherEntryWithMoreThanTwoPartsOffersNoUndo() {
        seed(921, Kind.WEATHER, "moon", "a|b|c", "x|y");
        HistoryApi history = history();
        assertThat(shown(history, 921).canRollback()).isFalse();
        assertThat(code(history.rollback(921))).isEqualTo("History.NoUndo");
    }

    @Test
    void aNewWarpEntryFromTheOldFormatHasNothingToRestoreEither() {
        seed(902, Kind.WARP, "arena", "", "default 1, 2, 3");
        HistoryApi history = history();
        assertThat(shown(history, 902).canRollback()).isFalse();
        assertThat(code(history.rollback(902))).isEqualTo("History.NoUndo");
    }
}
