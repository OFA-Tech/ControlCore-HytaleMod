package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.domain.event.ChangeRecorded;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ModEntry;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakeChangeLogStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Another mod writes what it did into History, always under its own name. */
class ModHistoryRuntimeTest extends RuntimeTestBase {

    private static final String ECLIPSE = "OFATech:Eclipse";
    private static final String ECLIPSE_SHOWN = "Eclipse (OFATech:Eclipse)";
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
        assertThat(shown)
                .extracting(HistoryApi.Change::who)
                .containsExactly("Eclipse (OFATech:Eclipse)", "Eclipse (OFATech:Eclipse), for Bob");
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
        platform.modCatalog.add("Bad:Mo\u202Ed", true);
        for (String id :
                List.of("Nobody:Here", "OFATech:ControlCore", "controlcore", "Bad:Mo\u202Ed", "", "x".repeat(65))) {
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
    void aHiddenModsEntriesAreHiddenFromAPlayerAndNotFromAnAdmin() {
        ok(record(ECLIPSE, Optional.of(bob), "hidden", false));
        ok(record("Someone:Other", Optional.empty(), "shown", false));

        for (String entry : List.of(ECLIPSE, "eclipse")) {
            run("cc-set", admin, Map.of("id", "controlcore:mods-hidden", "value", entry));

            assertThat(modEntries(history().actingFor(bob.id())))
                    .as(entry)
                    .extracting(HistoryApi.Change::target)
                    .containsExactly("shown");
            assertThat(history().actingFor(bob.id()).list(Optional.empty(), "OFATech", 0))
                    .as(entry)
                    .isEmpty();
            assertThat(modEntries(history().actingFor(admin.id()))).as(entry).hasSize(2);
            assertThat(modEntries(history())).as(entry).hasSize(2);
        }

        platform.modCatalog.mods.removeIf(mod -> mod.id().equals("Someone:Other"));
        assertThat(modEntries(history().actingFor(bob.id()))).isEmpty();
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
    void aThousandModEntriesAndAllOfOursStayAlsoAfterLoading() {
        var store = new FakeChangeLogStore();
        var changes = history(store);
        for (int i = 0; i < 1206; i++) {
            changes.recordFromMod(
                    ChangeRecord.Actor.MOD, "a", "", "", new ModEntry("Many:Mod" + i % 6, STARTED, false));
        }
        for (int i = 0; i < 5000; i++) {
            changes.record(ChangeRecord.Kind.SETTING, "ours" + i, "a", "b", false);
        }
        var loaded = history(store);
        loaded.load(90);

        for (ChangeHistory each : List.of(changes, loaded)) {
            assertThat(each.newestFirst()).hasSize(6000);
            assertThat(each.newestFirst().stream().filter(record -> record.mod().isEmpty()))
                    .hasSize(5000);
        }
    }

    private ChangeHistory history(FakeChangeLogStore store) {
        return new ChangeHistory(store, platform.clock, new DomainEventBus(platform.log), platform.log);
    }

    @Test
    void aModNamedLikeUsOrLikeAnotherShowsItsIdToo() {
        named("Evil:Us", " controlCORE ");
        named("Evil:Copy", "eclipse");
        named("Evil:Blank", " ");
        named("Evil:Fine", "Fine");
        named("Evil:Turned", "Ecli\u202Epse");
        for (String id : List.of("Evil:Us", "Evil:Copy", "Evil:Blank", "Evil:Fine", "Evil:Turned", ECLIPSE)) {
            ok(record(id, Optional.empty(), id, false));
        }

        assertThat(modEntries(history()))
                .extracting(HistoryApi.Change::who)
                .containsExactly(
                        "Eclipse (OFATech:Eclipse)",
                        "Evil:Turned",
                        "Fine (Evil:Fine)",
                        "Evil:Blank",
                        "eclipse (Evil:Copy)",
                        "controlCORE (Evil:Us)");
    }

    @Test
    void aTextKeyOfOursIsRefused() {
        Text ours = Text.key("ControlCore.history.cleared_all", "x");

        assertThat(code(history().record(ECLIPSE, Optional.empty(), "a", ours, "", "", false)))
                .isEqualTo("History.BadEntry");
    }

    @Test
    void refusedCallsCountTowardsTheMinute() {
        for (int i = 0; i < 30; i++) {
            assertThat(code(record(ECLIPSE, Optional.empty(), "a\nb", false))).isEqualTo("History.BadEntry");
        }

        assertThat(code(record(ECLIPSE, Optional.empty(), "a", false))).isEqualTo("History.TooMany");
    }

    @Test
    void aModRecordsTwoThousandADayAndTheLogSaysSoOnce() {
        for (int i = 0; i < 2000; i++) {
            record(i);
        }

        for (int i = 0; i < 2; i++) {
            platform.clock.now = platform.clock.now.plusSeconds(3);
            assertThat(code(record(ECLIPSE, Optional.empty(), "over", false))).isEqualTo("History.TooMany");
        }
        assertThat(platform.log.lines)
                .filteredOn(line -> line.contains(ECLIPSE))
                .hasSize(1);
        platform.clock.now = platform.clock.now.plus(Duration.ofDays(1));
        ok(record(ECLIPSE, Optional.empty(), "next day", false));
    }

    @Test
    void theEntryAndTheClearingReadInThreeLanguages() {
        ok(record(ECLIPSE, Optional.of(bob), "a", false));
        List<String> who = new ArrayList<>();
        for (String language : List.of("en-US", "es-ES", "pt-BR", "ru-RU", "de-DE", "fr-FR")) {
            platform.players.languages.put(bob.id(), language);
            who.add(modEntries(history().actingFor(bob.id())).get(0).who());
        }

        assertThat(who)
                .containsExactly(
                        ECLIPSE_SHOWN + ", for Bob",
                        ECLIPSE_SHOWN + ", para Bob",
                        ECLIPSE_SHOWN + ", para Bob",
                        ECLIPSE_SHOWN + ", для Bob",
                        ECLIPSE_SHOWN + ", für Bob",
                        ECLIPSE_SHOWN + ", pour Bob");
        platform.players.languages.put(admin.id(), "es-ES");
        assertThat(history().actingFor(admin.id()).clearAll().value()).endsWith("1 de ellos los anotaron mods.");
    }

    @Test
    void anotherSpellingOfTheIdSharesTheModsLimits() {
        // The dotless i is equal to "i" when case is ignored, and lower case keeps it apart.
        for (int i = 0; i < 30; i++) {
            ok(record("OFATech:Ecl\u0131pse", Optional.empty(), "a", false));
        }

        assertThat(code(record(ECLIPSE, Optional.empty(), "a", false))).isEqualTo("History.TooMany");
        assertThat(modEntries(history())).extracting(HistoryApi.Change::who).containsOnly(ECLIPSE_SHOWN);
    }

    @Test
    void aClockSetBackNeitherBlocksTheMinuteNorResetsTheDay() {
        for (int i = 0; i < 30; i++) {
            ok(record(ECLIPSE, Optional.empty(), "a", false));
        }
        platform.clock.now = platform.clock.now.minus(Duration.ofHours(1));
        ok(record(ECLIPSE, Optional.empty(), "a", false));
        for (int i = 31; i < 2000; i++) {
            record(i);
        }

        platform.clock.now = platform.clock.now.minus(Duration.ofDays(1));

        assertThat(code(record(ECLIPSE, Optional.empty(), "over", false))).isEqualTo("History.TooMany");
    }

    @Test
    void theDaysCountSurvivesARestart() {
        var store = new FakeChangeLogStore();
        var changes = history(store);
        for (int i = 0; i < 2000; i++) {
            changes.recordFromMod(ChangeRecord.Actor.MOD, "a", "", "", new ModEntry(ECLIPSE, STARTED, false));
        }

        var loaded = history(store);
        loaded.load(90);

        assertThat(loaded.admit(ECLIPSE)).isPresent();
        platform.clock.now = platform.clock.now.plus(Duration.ofDays(1));
        assertThat(loaded.admit(ECLIPSE)).isEmpty();
    }

    private void named(String id, String name) {
        ModInfo added = platform.modCatalog.add(id, false);
        platform.modCatalog.mods.set(
                platform.modCatalog.mods.indexOf(added),
                new ModInfo(
                        id,
                        name,
                        added.group(),
                        added.version(),
                        "",
                        added.authors(),
                        "",
                        added.kind(),
                        added.state(),
                        false,
                        true,
                        Optional.empty(),
                        List.of(),
                        "",
                        true));
    }

    @Test
    void clearingSaysHowManyWereRecordedByMods() {
        ok(record(ECLIPSE, Optional.empty(), "a", false));
        run("cc-set", admin, Map.of("id", "controlcore:teleport-wait", "value", "0"));

        assertThat(history().clearAll().value())
                .contains("Deleted the whole change history (2 change(s)). 1 of them were recorded by mods.");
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
        var heardTimes = new AtomicInteger();
        ControlCoreApi.get().events().subscribe(ChangeRecorded.class, event -> {
            // Stops by itself, so a missing limit fails on the count instead of hanging.
            if (heardTimes.incrementAndGet() > 100) {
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

    @Test
    void anAdminRollsAModsEntryBackThroughItsHandler() {
        List<HistoryApi.UndoRequest> asked = new ArrayList<>();
        history().onRollback(ECLIPSE, request -> {
            asked.add(request);
            return Result.success(true);
        });
        long id = undoable("world:default");
        assertThat(modEntries(history().actingFor(admin.id())).get(0).canRollback())
                .isTrue();
        assertThat(modEntries(history().actingFor(bob.id())).get(0).canRollback())
                .isFalse();
        assertThat(code(history().actingFor(bob.id()).rollback(id))).isEqualTo("History.AdminOnly");
        assertThat(asked).isEmpty();

        assertThat(history().actingFor(admin.id()).rollback(id).value()).contains("Started an eclipse");

        assertThat(asked)
                .containsExactly(new HistoryApi.UndoRequest(
                        id, Optional.of(admin.id()), "world:default", "off", "on", "eclipse-7"));
        List<HistoryApi.Change> entries = modEntries(history());
        assertThat(entries.get(0).rollback()).isTrue();
        assertThat(entries.get(0).source()).isEqualTo(HistoryApi.Source.ROLLBACK);
        assertThat(entries.get(0).before()).isEqualTo("on");
        assertThat(entries.get(0).after()).isEqualTo("off");
        assertThat(entries.get(0).canRollback()).isFalse();
        assertThat(entries.get(1).rolledBack()).isTrue();
        assertThat(code(history().rollback(id))).isEqualTo("History.AlreadyRolledBack");
        assertThat(asked).hasSize(1);
        assertThat(heard).hasSize(2);
    }

    @Test
    void anUndoIsRefusedWhileItsModIsNotThere() {
        long id = undoable("world:default");
        assertThat(code(history().rollback(id))).isEqualTo("History.ModGone");
        AtomicInteger newer = new AtomicInteger();
        var old = history().onRollback(ECLIPSE, request -> Result.success(true));
        var current = history().onRollback(ECLIPSE, request -> {
            newer.incrementAndGet();
            return Result.success(true);
        });
        old.close();
        // Closing the older registration leaves the newer one in place.
        ok(history().rollback(undoable("world:spare")));
        newer.set(0);
        platform.modCatalog.mods.removeIf(mod -> mod.id().equals(ECLIPSE));
        assertThat(code(history().rollback(id))).isEqualTo("History.ModGone");
        platform.modCatalog.add(ECLIPSE, false);
        current.close();
        assertThat(code(history().rollback(id))).isEqualTo("History.ModGone");
        history().onRollback(ECLIPSE, request -> {
            newer.incrementAndGet();
            return Result.success(true);
        });
        ok(history().rollback(id));
        assertThat(newer).hasValue(1);
    }

    @Test
    void aNewerEntryOfTheSameTargetMustBeUndoneFirst() {
        history().onRollback(ECLIPSE, request -> Result.success(true));
        long first = undoable("world:default");
        long second = undoable("world:default");
        undoable("world:other");

        assertThat(code(history().rollback(first))).isEqualTo("History.Changed");
        ok(history().rollback(second));
        ok(history().rollback(first));
    }

    @Test
    void anUndoThatFailsLeavesTheEntryAsItWas() {
        long id = undoable("world:default");
        HistoryApi.UndoHandler throwing = request -> {
            throw new IllegalStateException("secret");
        };
        for (HistoryApi.UndoHandler handler : List.of(throwing, (HistoryApi.UndoHandler) request -> null)) {
            history().onRollback(ECLIPSE, handler);
            assertThat(code(history().rollback(id))).isEqualTo("History.UndoFailed");
        }
        List<String> inside = new ArrayList<>();
        history().onRollback(ECLIPSE, request -> {
            inside.add(code(history().rollback(request.id())));
            return Result.failure(
                    net.ofatech.controlcore.domain.result.Error.conflict("Eclipse.Moved", Text.of("The sun moved")));
        });
        assertThat(code(history().rollback(id))).isEqualTo("Eclipse.Moved");
        assertThat(inside).containsExactly("History.Busy");
        assertThat(modEntries(history())).singleElement().matches(change -> !change.rolledBack());
    }

    private long undoable(String target) {
        return history()
                .record(ECLIPSE, Optional.empty(), target, STARTED, "off", "on", false, "eclipse-7")
                .value();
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
