package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.WeatherApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.ports.game.WorldWeathers.Sky;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * CC-121: a weather change is undone from History: the forced weather and the saved one come back each as they
 * were, also when they differed, and nothing newer is overwritten.
 */
class WeatherUndoRuntimeTest extends RuntimeTestBase {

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

    private PlayerInfo builder;
    private PlayerInfo undoer;
    private PlayerInfo noRollback;
    private WeatherApi asBuilder;
    private HistoryApi undo;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        builder = platform.players.join("Builder");
        undoer = platform.players.join("Undoer");
        noRollback = platform.players.join("NoRollback");
        List<String> notAdmin = FakePlatform.andActionNodes(ADMIN_NODES);
        platform.deniedNodesFor.put(builder.id(), notAdmin);
        platform.deniedNodesFor.put(
                undoer.id(),
                notAdmin.stream()
                        .filter(node -> !node.equals("history") && !node.equals("history.rollback"))
                        .toList());
        platform.deniedNodesFor.put(noRollback.id(), notAdmin);
        for (PlayerInfo player : List.of(builder, undoer, noRollback)) {
            platform.connectedPublisher.publish(new PlayerJoined(player));
            platform.commandPermissions.grantWeather(player.id());
        }
        platform.weathers.world("default", "", "");
        platform.weathers.world("nether", "Zone3_Storm", "");
        platform.weathers.world("moon", "Zone1_Rain", "Zone1_Sunny");
        asBuilder = ControlCoreApi.get().world().actingFor(builder.id()).weather();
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

    private Sky sky(String world) {
        return platform.weathers.read(world).orElseThrow();
    }

    private HistoryApi.Change shown(long id) {
        return ControlCoreApi.get().history().list(Optional.empty(), "", 0).stream()
                .filter(change -> change.id() == id)
                .findFirst()
                .orElseThrow();
    }

    // ---- forced and saved come back separately

    @Test
    void anUndoBringsBackAForcedWeatherDifferentFromTheSavedOne() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone3_Storm", "Zone3_Storm"));
        ok(undo.rollback(last().id()));
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone1_Rain", "Zone1_Sunny"));
        assertThat(platform.weathers.restored).containsExactly("moon:Zone1_Rain:Zone1_Sunny");
    }

    @Test
    void anUndoBringsBackAForcedWeatherThatWasNeverSaved() {
        ok(asBuilder.clear("nether").join());
        assertThat(sky("nether")).isEqualTo(new Sky("nether", "", ""));
        ok(undo.rollback(last().id()));
        assertThat(sky("nether")).isEqualTo(new Sky("nether", "Zone3_Storm", ""));
    }

    @Test
    void anUndoBringsBackASavedWeatherThatIsNotForcedNow() {
        platform.weathers.world("dim", "", "Zone1_Sunny");
        ok(asBuilder.set("dim", "Zone1_Rain").join());
        ok(undo.rollback(last().id()));
        assertThat(sky("dim")).isEqualTo(new Sky("dim", "", "Zone1_Sunny"));
    }

    @Test
    void anUndoOfAChangeFromNormalWeatherPutsNormalWeatherBack() {
        ok(asBuilder.set("default", "Zone1_Rain").join());
        ok(undo.rollback(last().id()));
        assertThat(sky("default")).isEqualTo(new Sky("default", "", ""));
    }

    @Test
    void theUndoOfTheUndoPutsTheChangeBack() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        ok(undo.rollback(last().id()));
        ok(undo.rollback(last().id()));
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone3_Storm", "Zone3_Storm"));
    }

    @Test
    void aWeatherEntryOffersTheUndoOnTheScreenAndInTheApi() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        assertThat(shown(last().id()).canRollback()).isTrue();
    }

    // ---- changed again since

    @Test
    void aWeatherChangedAgainThroughControlCoreIsNotOverwritten() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long first = last().id();
        ok(asBuilder.set("moon", "Zone1_Rain").join());
        long before = records();
        assertThat(code(undo.rollback(first))).isEqualTo("History.Changed");
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone1_Rain", "Zone1_Rain"));
        assertThat(records()).isEqualTo(before);
        assertThat(shown(first).rolledBack()).isFalse();
    }

    @Test
    void aWeatherChangedByHytalesOwnCommandOnlyInTheLiveWeatherIsNotOverwritten() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.weathers.world("moon", "Zone1_Sunny", "Zone3_Storm");
        long before = records();
        assertThat(code(undo.rollback(id))).isEqualTo("History.Changed");
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone1_Sunny", "Zone3_Storm"));
        assertThat(records()).isEqualTo(before);
    }

    @Test
    void aWeatherChangedByHytalesOwnCommandOnlyInTheSavedWeatherIsNotOverwritten() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.weathers.world("moon", "Zone3_Storm", "Zone1_Sunny");
        assertThat(code(undo.rollback(id))).isEqualTo("History.Changed");
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone3_Storm", "Zone1_Sunny"));
    }

    @Test
    void aWeatherResetByHytalesOwnCommandIsNotOverwrittenEither() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.weathers.world("moon", "", "");
        assertThat(code(undo.rollback(id))).isEqualTo("History.Changed");
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "", ""));
    }

    @Test
    void aChangeInTheGapBetweenTheLookAndTheSwapIsNotOverwritten() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.weathers.beforeRestore = () -> platform.weathers.world("moon", "Zone3_Storm", "");
        long before = records();
        assertThat(code(undo.rollback(id))).isEqualTo("History.Changed");
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone3_Storm", ""));
        assertThat(records()).isEqualTo(before);
    }

    @Test
    void theNewerChangeIsRolledBackFirstAndThenTheOlderOne() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long first = last().id();
        ok(asBuilder.clear("moon").join());
        long second = last().id();
        assertThat(code(undo.rollback(first))).isEqualTo("History.Changed");
        ok(undo.rollback(second));
        ok(undo.rollback(first));
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone1_Rain", "Zone1_Sunny"));
    }

    // ---- the caller is never held by a slow world

    private void releaseTheWorld() {
        platform.weathers.hold = false;
        platform.weathers.held.forEach(Runnable::run);
        platform.weathers.held.clear();
    }

    @Test
    void theApiUndoLaterNeverHoldsTheCallingThreadWhileTheWorldIsSlow() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        long before = records();
        platform.weathers.hold = true;
        try {
            var called = java.util.concurrent.CompletableFuture.supplyAsync(() -> undo.rollbackLater(id));
            assertThat(called).succeedsWithin(java.time.Duration.ofSeconds(2));
            var answer = called.join().toCompletableFuture();
            assertThat(answer).isNotDone();
            assertThat(records()).isEqualTo(before);
            releaseTheWorld();
            assertThat(answer).succeedsWithin(java.time.Duration.ofSeconds(2));
            ok(answer.join());
            assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone1_Rain", "Zone1_Sunny"));
            assertThat(records()).isEqualTo(before + 1);
        } finally {
            releaseTheWorld();
        }
    }

    @Test
    void theRecordOfTheUndoCannotHoldTheCallingThreadEither() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.scheduler.holdApart = true;
        var called = java.util.concurrent.CompletableFuture.supplyAsync(() -> undo.rollbackLater(id));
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
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        long before = records();
        platform.weathers.hold = true;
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
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        long before = records();
        platform.weathers.hold = true;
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
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone1_Rain", "Zone1_Sunny"));
        assertThat(code(undo.rollbackLater(id).toCompletableFuture().join())).isEqualTo("History.AlreadyRolledBack");
    }

    // ---- who may

    @Test
    void anUndoNeedsHistorysRollbackRight() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        long before = records();
        HistoryApi without = ControlCoreApi.get().history().actingFor(noRollback.id());
        assertThat(without.rollback(id).isFailure()).isTrue();
        assertThat(sky("moon").forced()).isEqualTo("Zone3_Storm");
        assertThat(records()).isEqualTo(before);
    }

    @Test
    void anUndoToAForcedWeatherNeedsHytalesWeatherSetAskedAgainAtThePress() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.commandPermissions.set(undoer.id(), "weather set", false);
        long before = records();
        assertThat(code(undo.rollback(id))).isEqualTo("Weather.Forbidden");
        assertThat(records()).isEqualTo(before);
        assertThat(sky("moon").forced()).isEqualTo("Zone3_Storm");
        platform.commandPermissions.set(undoer.id(), "weather set", true);
        ok(undo.rollback(id));
    }

    @Test
    void anUndoToNormalWeatherNeedsHytalesWeatherResetAndNotTheSetOne() {
        ok(asBuilder.set("default", "Zone1_Rain").join());
        long id = last().id();
        platform.commandPermissions.set(undoer.id(), "weather reset", false);
        assertThat(code(undo.rollback(id))).isEqualTo("Weather.Forbidden");
        assertThat(sky("default").forced()).isEqualTo("Zone1_Rain");
        platform.commandPermissions.set(undoer.id(), "weather reset", true);
        platform.commandPermissions.set(undoer.id(), "weather set", false);
        ok(undo.rollback(id));
        assertThat(sky("default")).isEqualTo(new Sky("default", "", ""));
    }

    @Test
    void aPermissionThatCannotBeResolvedRefusesTheUndo() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.commandPermissions.fails = true;
        assertThat(code(undo.rollback(id))).isEqualTo("Weather.PermissionUnknown");
        assertThat(sky("moon").forced()).isEqualTo("Zone3_Storm");
        assertThat(shown(id).rolledBack()).isFalse();
    }

    @Test
    void aModOrTheConsoleWithoutActingForMayUndo() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        ok(ControlCoreApi.get().history().rollback(last().id()));
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "Zone1_Rain", "Zone1_Sunny"));
        assertThat(last().actor().player()).isEmpty();
    }

    // ---- the undo is recorded

    @Test
    void theUndoIsRecordedWithWhoDidItAndTheEntryIsMarkedUndone() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        long before = records();
        ok(undo.rollback(id));
        assertThat(records()).isEqualTo(before + 1);
        ChangeRecord record = last();
        assertThat(record.kind()).isEqualTo(Kind.WEATHER);
        assertThat(record.target()).isEqualTo("moon");
        assertThat(record.isRollback()).isTrue();
        assertThat(record.actor().player()).contains(undoer.id());
        assertThat(shown(id).rolledBack()).isTrue();
        assertThat(shown(id).canRollback()).isFalse();
        assertThat(code(undo.rollback(id))).isEqualTo("History.AlreadyRolledBack");
    }

    // ---- a world or weather type that is gone

    @Test
    void aWorldThatIsGoneIsRefusedWithTheWorldsName() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.weathers.skies.remove("moon");
        long before = records();
        Result<?> undone = undo.rollback(id);
        assertThat(code(undone)).isEqualTo("Weather.UnknownWorld");
        assertThat(undone.error().description()).contains("moon");
        assertThat(records()).isEqualTo(before);
        assertThat(shown(id).rolledBack()).isFalse();
    }

    @Test
    void aWorldThatIsNotThereIsNeverAskedToPutAnythingBack() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.weathers.skies.remove("moon");
        int[] asked = {0};
        platform.weathers.beforeRestore = () -> asked[0]++;
        assertThat(code(undo.rollback(id))).isEqualTo("Weather.UnknownWorld");
        assertThat(asked[0]).isZero();
    }

    @Test
    void aWorldThatGoesAwayWhileTheUndoIsOnItsWayIsRefusedAndNothingIsRecorded() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        long before = records();
        platform.weathers.beforeRestore = () -> platform.weathers.skies.remove("moon");
        Result<?> undone = undo.rollback(id);
        assertThat(code(undone)).isEqualTo("Weather.UnknownWorld");
        assertThat(undone.error().description()).contains("moon");
        assertThat(records()).isEqualTo(before);
        assertThat(shown(id).rolledBack()).isFalse();
    }

    @Test
    void anUndoToANormalSkyWithOnlyASavedWeatherLeftNeedsWeatherSetNotReset() {
        platform.weathers.world("moon", "", "Zone1_Sunny");
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.commandPermissions.set(undoer.id(), "weather set", false);
        platform.commandPermissions.set(undoer.id(), "weather reset", true);
        assertThat(code(undo.rollback(id))).isEqualTo("Weather.Forbidden");
        assertThat(sky("moon").forced()).isEqualTo("Zone3_Storm");
        platform.commandPermissions.set(undoer.id(), "weather set", true);
        ok(undo.rollback(id));
        assertThat(sky("moon")).isEqualTo(new Sky("moon", "", "Zone1_Sunny"));
    }

    @Test
    void aWeatherTypeThatIsGoneIsRefusedWithItsNameAndNothingChanges() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.weathers.types.remove("Zone1_Rain");
        long before = records();
        Result<?> undone = undo.rollback(id);
        assertThat(code(undone)).isEqualTo("Weather.UnknownType");
        assertThat(undone.error().description()).contains("Zone1_Rain");
        assertThat(sky("moon").forced()).isEqualTo("Zone3_Storm");
        assertThat(records()).isEqualTo(before);
    }

    @Test
    void aSavedWeatherTypeThatIsGoneIsRefusedToo() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        platform.weathers.types.remove("Zone1_Sunny");
        Result<?> undone = undo.rollback(id);
        assertThat(code(undone)).isEqualTo("Weather.UnknownType");
        assertThat(undone.error().description()).contains("Zone1_Sunny");
        assertThat(sky("moon").forced()).isEqualTo("Zone3_Storm");
    }

    @Test
    void anUndoToNormalWeatherDoesNotNeedAnyWeatherType() {
        ok(asBuilder.set("default", "Zone1_Rain").join());
        long id = last().id();
        platform.weathers.types.clear();
        ok(undo.rollback(id));
    }

    @Test
    void anUndoThatFailsInHytaleChangesNothingAndRecordsNothing() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        long id = last().id();
        long before = records();
        platform.weathers.fails = true;
        assertThat(code(undo.rollback(id))).isEqualTo("Weather.UndoFailed");
        assertThat(records()).isEqualTo(before);
        assertThat(shown(id).rolledBack()).isFalse();
        platform.weathers.fails = false;
        ok(undo.rollback(id));
    }

    @Test
    void whenHytalesWeatherPluginIsOffTheUndoSaysSo() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        platform.weathers.on = false;
        assertThat(code(undo.rollback(last().id()))).isEqualTo("Weather.Unavailable");
    }
}
