package net.ofatech.controlcore.domain.ports.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.ports.game.Warps.Restored;
import net.ofatech.controlcore.domain.ports.game.Warps.Warp;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

/** CC-121: putting a warp back prepares everything that can fail first and never leaves neither the old nor the new. */
class WarpSwapTest {

    private static final Warp OLD =
            new Warp("arena", "default", 1, 2, 3, 0.1f, 0.2f, 0.3f, "Someone", "2026-01-01T00:00:00Z", 7);
    private static final Warp HELD =
            new Warp("arena", "default", 9, 9, 9, 0f, 0f, 0f, "Other", "2026-02-02T00:00:00Z", 2);
    private static final Warp THEIRS = new Warp("arena", "default", 5, 5, 5, "Hytale");

    private final Map<String, Warp> table = new ConcurrentHashMap<>();
    private final List<String> calls = new ArrayList<>();
    private final RecordingLog log = new RecordingLog();

    private boolean failBuild;
    private boolean failAddWithoutPutting;
    private boolean failAddAfterPutting;
    private boolean failRemoveAfterRemoving;
    private boolean addFindsAnotherFirst;
    private Runnable duringFailedAdd = () -> {};

    private final WarpSwap.Table<Warp> fake = new WarpSwap.Table<>() {
        @Override
        public Optional<Warp> held(String id) {
            return Optional.ofNullable(table.get(id));
        }

        @Override
        public Warp shown(Warp held) {
            return held;
        }

        @Override
        public Warp build(Warp warp) {
            calls.add("build");
            if (failBuild) {
                throw new IllegalStateException("world gone");
            }
            return new Warp(
                    warp.id(),
                    warp.world(),
                    warp.x(),
                    warp.y(),
                    warp.z(),
                    warp.pitch(),
                    warp.yaw(),
                    warp.roll(),
                    warp.creator(),
                    warp.created(),
                    warp.version());
        }

        @Override
        public boolean removeIfSame(Warp held) {
            calls.add("remove");
            boolean removed = table.remove(held.id(), held);
            if (removed && failRemoveAfterRemoving) {
                throw new IllegalStateException("saving failed");
            }
            return removed;
        }

        @Override
        public boolean addIfAbsent(Warp made) {
            calls.add("add:" + made.x());
            if (addFindsAnotherFirst) {
                table.put(made.id(), THEIRS);
            }
            if (failAddWithoutPutting && made.same(OLD)) {
                duringFailedAdd.run();
                throw new IllegalStateException("add failed");
            }
            boolean added = table.putIfAbsent(made.id(), made) == null;
            if (added && failAddAfterPutting) {
                throw new IllegalStateException("saving failed");
            }
            return added;
        }
    };

    private Restored swap(Optional<Warp> expectedNow, Optional<Warp> old) {
        return WarpSwap.swap(fake, expectedNow, old, log);
    }

    @Test
    void aWarpThatCannotBeBuiltIsBuiltBeforeAnythingIsRemoved() {
        table.put("arena", HELD);
        failBuild = true;
        assertThat(swap(Optional.of(HELD), Optional.of(OLD))).isEqualTo(Restored.FAILED);
        assertThat(table).containsEntry("arena", HELD);
        assertThat(calls).doesNotContain("remove");
    }

    @Test
    void anAddThatFailsPutsTheHeldWarpBack() {
        table.put("arena", HELD);
        failAddWithoutPutting = true;
        assertThat(swap(Optional.of(HELD), Optional.of(OLD))).isEqualTo(Restored.FAILED);
        assertThat(table).containsEntry("arena", HELD);
    }

    @Test
    void aWarpSetUnderTheNameMeanwhileIsNotPutBackOver() {
        table.put("arena", HELD);
        failAddWithoutPutting = true;
        duringFailedAdd = () -> table.put("arena", THEIRS);
        assertThat(swap(Optional.of(HELD), Optional.of(OLD))).isEqualTo(Restored.FAILED);
        assertThat(table).containsEntry("arena", THEIRS);
    }

    @Test
    void ifEvenThePutBackFailsTheLogHoldsTheWholeWarpForTheAdmin() {
        table.put("arena", HELD);
        // every add fails: the one of the old warp, and then the one that puts the held warp back
        WarpSwap.Table<Warp> twice = new WarpSwap.Table<>() {
            @Override
            public Optional<Warp> held(String id) {
                return fake.held(id);
            }

            @Override
            public Warp shown(Warp held) {
                return held;
            }

            @Override
            public Warp build(Warp warp) {
                return warp;
            }

            @Override
            public boolean removeIfSame(Warp held) {
                return fake.removeIfSame(held);
            }

            @Override
            public boolean addIfAbsent(Warp made) {
                throw new IllegalStateException("Hytale cannot add");
            }
        };
        assertThat(WarpSwap.swap(twice, Optional.of(HELD), Optional.of(OLD), log))
                .isEqualTo(Restored.FAILED);
        assertThat(table).doesNotContainKey("arena");
        assertThat(log.contains(HELD.stored())).isTrue();
    }

    @Test
    void aFailureAfterTheWarpWentInLeavesTheOldWarpAndIsDone() {
        table.put("arena", HELD);
        failAddAfterPutting = true;
        assertThat(swap(Optional.of(HELD), Optional.of(OLD))).isEqualTo(Restored.DONE);
        assertThat(table.get("arena").same(OLD)).isTrue();
        assertThat(log.contains("arena")).isTrue();
    }

    @Test
    void aRemovalThatFailsAfterTakingTheWarpPutsItBack() {
        table.put("arena", HELD);
        failRemoveAfterRemoving = true;
        assertThat(swap(Optional.of(HELD), Optional.empty())).isEqualTo(Restored.FAILED);
        assertThat(table).containsEntry("arena", HELD);
    }

    @Test
    void anAddThatFindsAnotherWarpLeavesItAndLogsTheOneItTookAway() {
        table.put("arena", HELD);
        addFindsAnotherFirst = true;
        assertThat(swap(Optional.of(HELD), Optional.of(OLD))).isEqualTo(Restored.CHANGED);
        assertThat(table).containsEntry("arena", THEIRS);
        assertThat(log.contains(HELD.stored())).isTrue();
    }

    @Test
    void aChangedWarpIsLeftAlone() {
        table.put("arena", THEIRS);
        assertThat(swap(Optional.of(HELD), Optional.of(OLD))).isEqualTo(Restored.CHANGED);
        assertThat(table).containsEntry("arena", THEIRS);
        assertThat(calls).isEmpty();
    }

    @Test
    void theHappyWaysStillWork() {
        table.put("arena", HELD);
        assertThat(swap(Optional.of(HELD), Optional.of(OLD))).isEqualTo(Restored.DONE);
        assertThat(table.get("arena").same(OLD)).isTrue();
        assertThat(swap(Optional.of(OLD), Optional.empty())).isEqualTo(Restored.DONE);
        assertThat(table).isEmpty();
        assertThat(swap(Optional.empty(), Optional.of(OLD))).isEqualTo(Restored.DONE);
        assertThat(table.get("arena").same(OLD)).isTrue();
    }
}
