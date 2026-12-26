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

    @Test
    void aNewWarpEntryFromTheOldFormatHasNothingToRestoreEither() {
        seed(902, Kind.WARP, "arena", "", "default 1, 2, 3");
        HistoryApi history = history();
        assertThat(shown(history, 902).canRollback()).isFalse();
        assertThat(code(history.rollback(902))).isEqualTo("History.NoUndo");
    }
}
