package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.domain.event.ChangeRecorded;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ModEntry;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakeChangeLogStore;
import net.ofatech.controlcore.fakes.FakeClock;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Another mod writes what it did into History, always under its own name. */
class ModHistoryRuntimeTest extends RuntimeTestBase {

    private static final String ECLIPSE = "OFATech:Eclipse";
    private static final Text STARTED = Text.key("eclipse.history.started", "Started an eclipse");

    private PlayerInfo admin;
    private PlayerInfo bob;
    private final List<ChangeRecorded> heard = new ArrayList<>();

    @BeforeEach
    void start() {
        platform.modCatalog.add(ECLIPSE, false);
        platform.modCatalog.add("Someone:Other", false);
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        bob = platform.players.join("Bob");
        platform.deniedNodesFor.put(bob.id(), List.of("admin", "settings"));
        ControlCoreApi.get().events().subscribe(ChangeRecorded.class, heard::add);
    }

    @Test
    void anEntryShowsTheModFirstAlsoForAPlayerAndKeepsBeforeEqualToAfter() {
        ok(record(ECLIPSE, Optional.of(bob), "world:default", false));
        ok(record(ECLIPSE, Optional.empty(), "world:default", false));

        List<HistoryApi.Change> shown = modEntries(history());
        assertThat(shown).extracting(HistoryApi.Change::who).containsExactly("Eclipse", "Eclipse, for Bob");
        assertThat(shown.get(1).actor()).contains(bob.id());
        assertThat(shown.get(1).what()).isEqualTo("Started an eclipse");
        assertThat(shown.get(1).source()).isEqualTo(HistoryApi.Source.API);
        assertThat(shown.get(1).canRollback()).isFalse();
        assertThat(code(history().rollback(shown.get(1).id()))).isEqualTo("History.NoRollback");
        assertThat(heard).hasSize(2);
    }

    @Test
    void onlyAModThatIsInstalledAndRunningCanRecord() {
        // Ours is running, and still no mod may record under its name.
        platform.modCatalog.add("OFATech:ControlCore", true);
        for (String id : List.of("Nobody:Here", "OFATech:ControlCore", "controlcore", "", "x".repeat(65))) {
            assertThat(code(record(id, Optional.empty(), "a", false))).isEqualTo("History.UnknownMod");
        }
        assertNothingRecorded();
    }

    @Test
    void aRefusedValueLeavesNothingBehind() {
        var api = history();
        String hidden = "a‮b";
        List<Result<Long>> refused = List.of(
                api.record(ECLIPSE, Optional.empty(), "x".repeat(101), STARTED, "", "", false),
                api.record(ECLIPSE, Optional.empty(), "a\nb", STARTED, "", "", false),
                api.record(ECLIPSE, Optional.empty(), "a", STARTED, "x".repeat(201), "", false),
                api.record(ECLIPSE, Optional.empty(), "a", STARTED, "", hidden, false),
                api.record(ECLIPSE, Optional.empty(), "a", Text.of(hidden), "", "", false),
                api.record(ECLIPSE, Optional.empty(), "a", Text.of(" "), "", "", false),
                api.record(ECLIPSE, Optional.empty(), "a", STARTED.with("n", "x".repeat(101)), "", "", false),
                api.record(
                        ECLIPSE,
                        Optional.empty(),
                        "a",
                        STARTED.with("a", 1, "b", 2, "c", 3, "d", 4, "e", 5, "f", 6, "g", 7, "h", 8, "i", 9),
                        "",
                        "",
                        false));

        assertThat(refused).extracting(ModHistoryRuntimeTest::code).containsOnly("History.BadEntry");
        assertNothingRecorded();
    }

    @Test
    void anAdminOnlyEntryIsHiddenFromOthersAndSaysSoToListeners() {
        ok(record(ECLIPSE, Optional.empty(), "secret", true));
        ok(record(ECLIPSE, Optional.empty(), "open", false));

        assertThat(modEntries(history().actingFor(bob.id())))
                .extracting(HistoryApi.Change::target)
                .containsExactly("open");
        assertThat(modEntries(history().actingFor(admin.id()))).hasSize(2);
        assertThat(heard).extracting(event -> event.change().adminOnly()).containsExactly(true, false);
    }

    @Test
    void actingForAPlayerNamesThatPlayerAndNobodyElse() {
        var asBob = history().actingFor(bob.id());

        assertThat(code(asBob.record(ECLIPSE, Optional.of(admin.id()), "a", STARTED, "", "", false)))
                .isEqualTo("History.Forbidden");
        assertNothingRecorded();
        ok(asBob.record(ECLIPSE, Optional.empty(), "a", STARTED, "", "", false));

        assertThat(heard.get(0).change().actor().player()).contains(bob.id());
    }

    @Test
    void aModIsLimitedPerMinuteWithItsOwnErrorCode() {
        for (int i = 0; i < 30; i++) {
            ok(record(ECLIPSE, Optional.empty(), "a", false));
        }

        assertThat(code(record(ECLIPSE, Optional.empty(), "a", false))).isEqualTo("History.TooMany");
        ok(record("Someone:Other", Optional.empty(), "a", false));
        platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(61));
        ok(record(ECLIPSE, Optional.empty(), "a", false));
    }

    @Test
    void aModDropsOnlyItsOwnOldestEntryAndNeverOneOfOurs() {
        ok(record("Someone:Other", Optional.empty(), "other", false));
        assertThat(run("cc-set", admin, Map.of("id", "controlcore:teleport-wait", "value", "0")))
                .doesNotStartWith("refused");
        for (int i = 0; i < 201; i++) {
            record(i);
        }

        List<String> targets =
                modEntries(history()).stream().map(HistoryApi.Change::target).toList();
        assertThat(targets).hasSize(201).contains("other", "200", "1").doesNotContain("0");
        assertThat(history().list(Optional.of(HistoryApi.Kind.SETTING), "", 0)).hasSize(1);
    }

    @Test
    void allModsTogetherKeepAThousand() {
        for (int i = 0; i < 6; i++) {
            platform.modCatalog.add("Many:Mod" + i, false);
        }
        for (int i = 0; i < 1001; i++) {
            platform.clock.now = platform.clock.now.plusSeconds(1);
            ok(record("Many:Mod" + i % 6, Optional.empty(), Integer.toString(i), false));
        }

        List<String> targets =
                modEntries(history()).stream().map(HistoryApi.Change::target).toList();
        assertThat(targets).hasSize(1000).contains("1", "1000").doesNotContain("0");
    }

    @Test
    void modEntriesTakeNoRoomFromOurFiveThousand() {
        var changes =
                new ChangeHistory(new FakeChangeLogStore(), new FakeClock(), new DomainEventBus(new RecordingLog()));
        for (int i = 0; i < 5000; i++) {
            changes.record(ChangeRecord.Kind.SETTING, "ours" + i, "a", "b", false);
        }
        changes.recordFromMod(ChangeRecord.Actor.MOD, "a", "", "", new ModEntry(ECLIPSE, STARTED, false));

        assertThat(changes.newestFirst())
                .hasSize(5001)
                .extracting(ChangeRecord::target)
                .contains("ours0");
    }

    @Test
    void clearingSaysHowManyWereRecordedByMods() {
        ok(record(ECLIPSE, Optional.empty(), "a", false));
        run("cc-set", admin, Map.of("id", "controlcore:teleport-wait", "value", "0"));

        assertThat(history().clearAll().value()).contains("2").contains("1 of them");
    }

    @Test
    void aListenerThatRecordsAtOnceIsRefused() {
        List<String> answers = new ArrayList<>();
        ControlCoreApi.get()
                .events()
                .subscribe(
                        ChangeRecorded.class,
                        event -> answers.add(code(record(ECLIPSE, Optional.empty(), "again", false))));

        ok(record(ECLIPSE, Optional.empty(), "a", false));

        assertThat(answers).containsExactly("History.Loop");
        assertThat(modEntries(history())).hasSize(1);
        ok(record(ECLIPSE, Optional.empty(), "later", false));
    }

    @Test
    void aListenerThatRecordsFromAnotherThreadIsStoppedByTheLimit() {
        List<String> answers = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(ChangeRecorded.class, event -> {
            // Stops by itself, so a missing limit fails on the count instead of hanging.
            if (answers.size() >= 100) {
                return;
            }
            Thread thread = new Thread(() -> answers.add(code(record(ECLIPSE, Optional.empty(), "again", false))));
            thread.start();
            try {
                thread.join();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });

        ok(record(ECLIPSE, Optional.empty(), "a", false));

        assertThat(modEntries(history())).hasSize(30);
        assertThat(answers).contains("History.TooMany");
    }

    @Test
    void anEntryReadsProperlyAfterItsModIsGone() {
        ok(record(ECLIPSE, Optional.of(bob), "a", false));
        platform.modCatalog.mods.removeIf(mod -> mod.id().equals(ECLIPSE));

        HistoryApi.Change shown = modEntries(history()).get(0);

        assertThat(shown.who()).isEqualTo(ECLIPSE + ", for Bob");
        assertThat(shown.what()).isEqualTo("Started an eclipse");
    }

    private void record(int number) {
        platform.clock.now = platform.clock.now.plusSeconds(3);
        ok(record(ECLIPSE, Optional.empty(), Integer.toString(number), false));
    }

    private Result<Long> record(String mod, Optional<PlayerInfo> player, String target, boolean adminOnly) {
        return history().record(mod, player.map(PlayerInfo::id), target, STARTED, "", "", adminOnly);
    }

    private void assertNothingRecorded() {
        assertThat(modEntries(history())).isEmpty();
        assertThat(heard).isEmpty();
        assertThat(platform.changeLog.records).isEmpty();
    }

    private static HistoryApi history() {
        return ControlCoreApi.get().history();
    }

    private static List<HistoryApi.Change> modEntries(HistoryApi api) {
        return api.list(Optional.of(HistoryApi.Kind.MOD_ACTION), "", 0);
    }

    private static void ok(Result<?> result) {
        assertThat(code(result)).isEqualTo("ok");
    }

    private static String code(Result<?> result) {
        return result.isSuccess() ? "ok" : result.error().code();
    }

    private String run(String command, PlayerInfo player, Map<String, Object> args) {
        var result = platform.commands.run(command, player, args);
        return result.fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
    }
}
