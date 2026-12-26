package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.GuideApi;
import net.ofatech.controlcore.application.guide.GuideProgress;
import net.ofatech.controlcore.application.guide.GuideService;
import net.ofatech.controlcore.domain.event.GuideBookmarksChanged;
import net.ofatech.controlcore.domain.event.GuideUnlocked;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuidePart;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The Guide's content, limits, unlocks, saving, bookmarks and what each {@code actingFor} handle may do. */
@SuppressWarnings("deprecation")
class GuideRuntimeTest extends RuntimeTestBase {

    static final List<String> ADMIN_NODES = List.of(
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
    static final String UNLOCKS = "mod:controlcore:guide-unlocks:acme";
    static final String SEEN = "acme:seen-wolf";

    final List<GuideUnlocked> unlocked = new CopyOnWriteArrayList<>();
    final List<GuideBookmarksChanged> bookmarked = new CopyOnWriteArrayList<>();
    GuideApi guide;
    PlayerInfo ana;
    PlayerInfo bob;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        guide = ControlCoreApi.get().guide();
        ana = platform.players.join("Ana");
        bob = platform.players.join("Bob");
        ControlCoreApi.get().events().subscribe(GuideUnlocked.class, unlocked::add);
        ControlCoreApi.get().events().subscribe(GuideBookmarksChanged.class, bookmarked::add);
    }

    static GuideEntry entry(String id) {
        return GuideEntry.of(id, Text.of("Entry " + id), List.of(GuidePart.paragraph(Text.of("About " + id))));
    }

    static GuideChapter chapter(String id, GuideEntry... entries) {
        return GuideChapter.of(id, Text.of("Chapter " + id), List.of(entries));
    }

    static GuideChapter chapterOf(String mod, String id, int entries) {
        return chapter(
                mod + ":" + id,
                IntStream.range(0, entries)
                        .mapToObj(n -> entry(mod + ":" + id + "-" + n))
                        .toArray(GuideEntry[]::new));
    }

    static String code(Result<?> result) {
        assertThat(result.isFailure()).as("%s", result).isTrue();
        return result.error().code();
    }

    void wolf() {
        assertThat(guide.register(
                                "acme",
                                chapter(
                                        "acme:moons",
                                        entry("acme:moon"),
                                        entry("acme:wolf").lockedBy(SEEN)))
                        .isSuccess())
                .isTrue();
    }

    @Test
    void aChapterIsRegisteredReadAndReplacedByTheSameId() {
        wolf();
        assertThat(guide.chapters()).extracting(GuideChapter::id).containsExactly("acme:moons");
        assertThat(guide.entry("acme:wolf")).isPresent();

        assertThat(guide.register("acme", chapter("ACME:Moons", entry("acme:moon-2")))
                        .isSuccess())
                .isTrue();

        assertThat(guide.chapters()).hasSize(1);
        assertThat(guide.entry("acme:wolf")).isEmpty();
        assertThat(guide.entry("acme:moon-2")).isPresent();

        assertThat(guide.unregister("acme", "acme:moons").isSuccess()).isTrue();
        assertThat(guide.chapters()).isEmpty();
    }

    @Test
    void aChapterOfAnotherModOrANameTwiceIsRefused() {
        wolf();

        assertThat(code(guide.register("acme", chapter("other:moons", entry("other:a")))))
                .isEqualTo("Guide.WrongMod");
        assertThat(code(guide.register("acme", chapter("acme:more", entry("other:a")))))
                .isEqualTo("Guide.WrongMod");
        assertThat(code(guide.register("acme", chapter("acme:more", entry("acme:wolf")))))
                .isEqualTo("Guide.DuplicateEntry");
        assertThat(code(guide.register("acme", chapter("acme:more", entry("acme:a"), entry("acme:a")))))
                .isEqualTo("Guide.DuplicateEntry");
        assertThat(guide.chapters()).extracting(GuideChapter::id).containsExactly("acme:moons");
    }

    @Test
    void aRefusedChapterOrEntryIsWarnedInTheLogOncePerModAndReason() {
        wolf();

        guide.register("acme", chapter("other:moons", entry("other:a")));
        guide.register("acme", chapter("other:moons", entry("other:b")));
        guide.register("acme", chapter("acme:more", entry("acme:wolf")));
        guide.register("acme", chapter("acme:again", entry("acme:moon")));

        List<String> warnings = platform.log.lines.stream()
                .filter(line -> line.startsWith("WARN Guide: "))
                .toList();
        assertThat(warnings).hasSize(2);
        assertThat(warnings.get(0)).contains("other:moons").contains("acme");
        assertThat(warnings.get(1)).contains("acme:wolf");
    }

    @Test
    void aChapterIdOfAnotherModIsRefusedWhateverItsEntriesAre() {
        assertThat(code(guide.register("acme", chapter("other:moons", entry("acme:a")))))
                .isEqualTo("Guide.WrongMod");
        assertThat(code(guide.register("acme", chapter("other:empty")))).isEqualTo("Guide.WrongMod");
        assertThat(code(guide.unregister("acme", "other:moons"))).isEqualTo("Guide.WrongMod");
        assertThat(guide.chapters()).isEmpty();
    }

    @Test
    void anIdOfMoreThan64CharactersIsRefusedWhenMade() {
        String longId = "acme:" + "k".repeat(60);

        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> entry(longId)))
                .hasMessageContaining("64");
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> entry("acme:" + "k".repeat(59))))
                .isNull();
    }

    @Test
    void eachContentLimitIsRefusedAndNamesTheModOnlyInTheLogAndTheAnswer() {
        for (int number = 0; number < 20; number++) {
            assertThat(guide.register("acme", chapterOf("acme", "c" + number, 1))
                            .isSuccess())
                    .isTrue();
        }
        Result<Void> twentyFirst = guide.register("acme", chapterOf("acme", "c20", 1));
        assertThat(code(twentyFirst)).isEqualTo("Guide.TooManyChapters");
        assertThat(twentyFirst.error().description()).contains("acme").contains("20");
        assertThat(guide.register("acme", chapterOf("acme", "c3", 2)).isSuccess())
                .as("the same chapter again is a replacement")
                .isTrue();

        assertThat(code(guide.register("beta", chapterOf("beta", "big", 501)))).isEqualTo("Guide.TooManyEntries");
        assertThat(guide.register("beta", chapterOf("beta", "big", 500)).isSuccess())
                .isTrue();
        assertThat(code(guide.register("beta", chapterOf("beta", "more", 1)))).isEqualTo("Guide.TooManyEntries");
        assertThat(guide.register("gamma", chapterOf("gamma", "free", 1)).isSuccess())
                .as("a mod at its limit blocks no other mod")
                .isTrue();

        GuideEntry heavy = GuideEntry.of(
                "gamma:heavy",
                Text.of("Heavy"),
                IntStream.range(0, 41)
                        .mapToObj(n -> GuidePart.paragraph(Text.of("p" + n)))
                        .toList());
        assertThat(code(guide.register("gamma", chapter("gamma:more", heavy)))).isEqualTo("Guide.TooManyParts");
        assertThat(platform.log.lines.stream()
                        .filter(line -> line.contains("acme"))
                        .count())
                .as("each limit is logged once, so Health says which mod and which limit")
                .isEqualTo(1);
        guide.register("acme", chapterOf("acme", "c21", 1));
        assertThat(platform.log.lines.stream()
                        .filter(line -> line.contains("acme"))
                        .count())
                .isEqualTo(1);
    }

    @Test
    void theTotalsStopTheNextModWhateverItsOwnLimit() {
        for (int mod = 0; mod < 5; mod++) {
            for (int number = 0; number < 20; number++) {
                assertThat(guide.register("m" + mod, chapterOf("m" + mod, "c" + number, 1))
                                .isSuccess())
                        .isTrue();
            }
        }
        assertThat(code(guide.register("m5", chapterOf("m5", "c0", 1)))).isEqualTo("Guide.TooManyChaptersInAll");
        assertThat(guide.chapters()).hasSize(100);
    }

    @Test
    void theTotalOfEntriesStopsTheNextMod() {
        for (int mod = 0; mod < 4; mod++) {
            assertThat(guide.register("m" + mod, chapterOf("m" + mod, "c", 500)).isSuccess())
                    .isTrue();
        }
        assertThat(code(guide.register("m4", chapterOf("m4", "c", 1)))).isEqualTo("Guide.TooManyEntriesInAll");
        assertThat(guide.register("m0", chapterOf("m0", "c", 400)).isSuccess())
                .as("a replacement that is smaller always fits")
                .isTrue();
    }

    @Test
    void unlockingChangesInMemoryAtOnceAndTellsOnlyAboutARealChange() {
        wolf();

        assertThat(guide.unlock(ana.id(), SEEN).isSuccess()).isTrue();
        assertThat(guide.unlocked(ana.id())).containsExactly(SEEN);
        assertThat(guide.unlock(ana.id(), "ACME:Seen-Wolf").isSuccess()).isTrue();

        assertThat(unlocked).hasSize(1);
        assertThat(unlocked.getFirst().player()).isEqualTo(ana.id());
        assertThat(unlocked.getFirst().key()).isEqualTo(SEEN);
        assertThat(unlocked.getFirst().entries()).containsExactly("acme:wolf");
        assertThat(guide.unlocked(bob.id())).isEmpty();

        assertThat(guide.lock(ana.id(), SEEN).isSuccess()).isTrue();
        assertThat(guide.lock(ana.id(), SEEN).isSuccess()).isTrue();
        assertThat(guide.unlocked(ana.id())).isEmpty();
        assertThat(unlocked).hasSize(1);
        assertThat(code(guide.unlock(ana.id(), "nonsense"))).isEqualTo("Guide.InvalidKey");
        assertThat(code(guide.unlock(ana.id(), "acme:" + "k".repeat(60)))).isEqualTo("Guide.InvalidKey");
    }

    @Test
    void anUnlockForAPlayerWhoIsNotOnlineIsKept() {
        wolf();
        platform.players.leave(ana);

        assertThat(guide.unlock(ana.id(), SEEN).isSuccess()).isTrue();

        assertThat(guide.unlocked(ana.id())).containsExactly(SEEN);
        assertThat(platform.playerData.get(ana.id(), UNLOCKS).orElseThrow()).contains(SEEN);
    }

    @Test
    void aModAtItsLimitOf1000KeysBlocksNoOtherMod() {
        for (int number = 0; number < 1000; number++) {
            assertThat(guide.unlock(ana.id(), "acme:k" + number).isSuccess()).isTrue();
        }

        Result<Void> next = guide.unlock(ana.id(), "acme:k1000");

        assertThat(code(next)).isEqualTo("Guide.TooManyUnlocks");
        assertThat(next.error().description()).contains("acme").contains("1000");
        assertThat(guide.unlock(ana.id(), "acme:k5").isSuccess())
                .as("a key it has is not new")
                .isTrue();
        assertThat(guide.unlock(ana.id(), "beta:first").isSuccess()).isTrue();
        assertThat(guide.unlocked(ana.id())).contains("beta:first").hasSize(1001);
        assertThat(unlocked).hasSize(1001);
        assertThat(platform.log.lines.stream()
                        .filter(line -> line.contains("1000"))
                        .count())
                .isEqualTo(1);
        guide.unlock(ana.id(), "acme:k1001");
        assertThat(platform.log.lines.stream()
                        .filter(line -> line.contains("1000"))
                        .count())
                .isEqualTo(1);
    }

    @Test
    void theKeysAreKeptInMemoryAndTheSavedTextIsNotParsedOnEachRead() {
        wolf();
        guide.unlock(ana.id(), SEEN);
        guide.unlocked(ana.id());
        int before = platform.saveText.reads.get();

        for (int number = 0; number < 50; number++) {
            assertThat(guide.unlocked(ana.id())).containsExactly(SEEN);
        }

        assertThat(platform.saveText.reads.get()).isEqualTo(before);
    }

    @Test
    void whatSomeoneElseWroteToTheSavedValueIsReadAgain() {
        wolf();
        guide.unlock(ana.id(), SEEN);
        platform.playerData.put(ana.id(), UNLOCKS, "{\"saveVersion\": 1, \"data\": [\"acme:other\"]}");

        assertThat(guide.unlocked(ana.id())).containsExactly("acme:other");
    }

    @Test
    void aSavedValueOfThisVersionIsReadAtTheFirstAskAndThenKeptInMemory() {
        wolf();
        platform.playerData.put(ana.id(), UNLOCKS, "{\"saveVersion\": 1, \"data\": [\"acme:a\",\"acme:b\"]}");

        assertThat(guide.unlocked(ana.id())).containsExactlyInAnyOrder("acme:a", "acme:b");
        assertThat(guide.unlock(ana.id(), "acme:c").isSuccess()).isTrue();
        assertThat(platform.playerData.get(ana.id(), UNLOCKS).orElseThrow())
                .contains("acme:a", "acme:b", "acme:c")
                .contains("\"saveVersion\": 1");
    }

    @Test
    void aSaveMadeByANewerVersionIsNeverWrittenOver() {
        wolf();
        String newer = "{\"saveVersion\":9,\"data\":[\"acme:future\"]}";
        platform.playerData.put(ana.id(), UNLOCKS, newer);

        assertThat(code(guide.unlock(ana.id(), SEEN))).isEqualTo("Saves.Protected");
        assertThat(code(guide.lock(ana.id(), "acme:future"))).isEqualTo("Saves.Protected");

        assertThat(guide.unlocked(ana.id())).isEmpty();
        assertThat(unlocked).isEmpty();
        assertThat(platform.playerData.get(ana.id(), UNLOCKS)).contains(newer);
    }

    @Test
    void aDamagedSaveIsSetAsideAndTheGuideStartsEmpty() {
        wolf();
        platform.playerData.put(ana.id(), UNLOCKS, "{{ not json");

        assertThat(guide.unlocked(ana.id())).isEmpty();
        assertThat(guide.unlock(ana.id(), SEEN).isSuccess()).isTrue();

        assertThat(guide.unlocked(ana.id())).containsExactly(SEEN);
        assertThat(platform.playerData.all().get(ana.id())).anySatisfy((key, value) -> {
            assertThat(key).startsWith("save-damaged:").endsWith(UNLOCKS);
            assertThat(value).isEqualTo("{{ not json");
        });
    }

    @Test
    void aSaveWithoutAVersionNumberIsLeftAloneBecauseThereIsNoStepForIt() {
        wolf();
        String old = "[\"acme:old\"]";
        platform.playerData.put(ana.id(), UNLOCKS, old);

        assertThat(code(guide.unlock(ana.id(), SEEN))).isEqualTo("Saves.Protected");

        assertThat(guide.unlocked(ana.id())).isEmpty();
        assertThat(platform.playerData.get(ana.id(), UNLOCKS)).contains(old);
    }

    @Test
    @SuppressWarnings("deprecation")
    void wipingAPlayersDataByAModLeavesTheGuideAlone() {
        wolf();
        guide.unlock(ana.id(), SEEN);
        guide.unlock(ana.id(), "acme:second");
        guide.bookmark(ana.id(), "acme:wolf");
        ControlCoreApi.get().playerData().put(ana.id(), "acme", "homes", "kept?");

        ControlCoreApi.get().playerData().removeAll(ana.id());

        assertThat(ControlCoreApi.get().playerData().get(ana.id(), "acme", "homes"))
                .isEmpty();
        assertThat(guide.unlocked(ana.id())).containsExactlyInAnyOrder(SEEN, "acme:second");
        assertThat(platform.playerData.get(ana.id(), UNLOCKS).orElseThrow()).contains(SEEN);
    }

    @Test
    void erasingControlCoresOwnIdLeavesTheGuideAloneAndIsToldOnceInTheLog() {
        wolf();
        guide.unlock(ana.id(), SEEN);

        ControlCoreApi.get().playerData().removeAll("controlcore", ana.id());

        assertThat(guide.unlocked(ana.id())).containsExactly(SEEN);
        assertThat(platform.log.lines)
                .filteredOn(line -> line.startsWith("WARN") && line.contains("removeAll"))
                .hasSize(1);
    }

    @Test
    void aValueRemovedFromOutsideLeavesNoUnlocksAndNoErrorAndNoStaleKeys() {
        wolf();
        guide.unlock(ana.id(), SEEN);
        guide.unlock(ana.id(), "acme:second");
        guide.unlock(bob.id(), SEEN);
        assertThat(guide.unlocked(ana.id())).hasSize(2);

        platform.playerData.remove(ana.id(), UNLOCKS);

        assertThat(guide.unlocked(ana.id())).isEmpty();
        assertThat(guide.unlocked(bob.id())).containsExactly(SEEN);
        assertThat(guide.unlock(ana.id(), "acme:third").isSuccess()).isTrue();
        assertThat(guide.unlocked(ana.id())).containsExactly("acme:third");
        assertThat(platform.playerData.get(ana.id(), UNLOCKS).orElseThrow())
                .contains("acme:third")
                .doesNotContain(SEEN)
                .doesNotContain("acme:second");
        assertThat(platform.log.lines)
                .noneMatch(line -> (line.startsWith("WARN") || line.startsWith("ERROR"))
                        && line.toLowerCase().contains("guide"));
    }

    @Test
    void aKeySentAgainAfterTheValueWasRemovedFromOutsideIsARealChange() {
        wolf();
        guide.unlock(ana.id(), SEEN);
        guide.unlock(ana.id(), "beta:other");

        platform.playerData.remove(ana.id(), UNLOCKS);
        platform.playerData.remove(ana.id(), "mod:controlcore:guide-unlocks:beta");

        assertThat(guide.unlocked(ana.id())).isEmpty();
        assertThat(guide.unlock(ana.id(), SEEN).isSuccess()).isTrue();
        assertThat(guide.unlocked(ana.id())).containsExactly(SEEN);
        assertThat(unlocked)
                .as("a key sent again after the value is gone is a real change")
                .hasSize(3);
    }

    @Test
    void eventsAreToldWithNoControlCoreLockHeld() throws InterruptedException {
        wolf();
        CountDownLatch finished = new CountDownLatch(1);
        List<String> seen = new CopyOnWriteArrayList<>();
        ControlCoreApi.get().events().subscribe(GuideUnlocked.class, event -> {
            if (!event.player().equals(ana.id())) {
                return;
            }
            Thread other = Thread.ofVirtual().start(() -> {
                seen.add(guide.unlocked(event.player()).toString());
                guide.lock(event.player(), event.key());
                guide.unlock(bob.id(), SEEN);
                finished.countDown();
            });
            try {
                other.join(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        guide.unlock(ana.id(), SEEN);

        assertThat(finished.await(5, TimeUnit.SECONDS))
                .as("another thread could use the Guide while the event was told")
                .isTrue();
        assertThat(seen).containsExactly("[" + SEEN + "]");
    }

    @Test
    void manyThreadsUnlockingTogetherLoseNothingAndMakeOneSavedValue() throws InterruptedException {
        List<Thread> threads = new ArrayList<>();
        for (int worker = 0; worker < 8; worker++) {
            int base = worker * 100;
            threads.add(Thread.ofPlatform().start(() -> {
                for (int number = 0; number < 100; number++) {
                    guide.unlock(ana.id(), "acme:k" + (base + number));
                    guide.unlocked(ana.id());
                }
            }));
        }
        for (Thread thread : threads) {
            thread.join(30_000);
        }

        assertThat(guide.unlocked(ana.id())).hasSize(800);
        assertThat(unlocked).hasSize(800);
        String saved = platform.playerData.get(ana.id(), UNLOCKS).orElseThrow();
        assertThat(saved.chars().filter(c -> c == 'k').count()).isEqualTo(800);
        assertThat(platform.playerData.flushes)
                .as("nothing is written to disk on each unlock")
                .isZero();
    }

    @Test
    void anActingHandleReadsAndBookmarksForOneselfAndChangesContentAndLocksOnlyForAdmins() {
        PlayerInfo admin = platform.players.join("Admin");
        PlayerInfo guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(guest.id(), FakePlatform.andActionNodes(ADMIN_NODES));
        wolf();
        guide.unlock(ana.id(), SEEN);
        GuideApi asGuest = guide.actingFor(guest.id());
        GuideApi asAdmin = guide.actingFor(admin.id());

        assertThat(code(asGuest.register("acme", chapter("acme:x", entry("acme:x1")))))
                .isEqualTo("Guide.Forbidden");
        assertThat(code(asGuest.unregister("acme", "acme:moons"))).isEqualTo("Guide.Forbidden");
        assertThat(code(asGuest.unlock(guest.id(), SEEN))).isEqualTo("Guide.Forbidden");
        assertThat(code(asGuest.lock(ana.id(), SEEN))).isEqualTo("Guide.Forbidden");
        assertThat(guide.chapters()).hasSize(1);
        assertThat(guide.unlocked(ana.id())).containsExactly(SEEN);

        assertThat(asGuest.unlocked(ana.id()))
                .as("another player's locks are not shown")
                .isEmpty();
        assertThat(asGuest.bookmarks(ana.id())).isEmpty();
        assertThat(asGuest.lastRead(ana.id())).isEmpty();
        assertThat(code(asGuest.bookmark(ana.id(), "acme:moon"))).isEqualTo("Guide.Forbidden");
        assertThat(asGuest.bookmark(guest.id(), "acme:moon").isSuccess()).isTrue();
        assertThat(asGuest.bookmarks(guest.id())).containsExactly("acme:moon");

        assertThat(asAdmin.unlocked(ana.id())).as("an admin sees them").containsExactly(SEEN);
        assertThat(asAdmin.unlock(ana.id(), "acme:another").isSuccess()).isTrue();
        assertThat(asAdmin.register("acme", chapter("acme:x", entry("acme:x1"))).isSuccess())
                .isTrue();
        assertThat(asAdmin.bookmarks(ana.id()))
                .as("reading is for oneself, also for an admin")
                .isEmpty();
        assertThat(code(asAdmin.bookmark(ana.id(), "acme:moon"))).isEqualTo("Guide.Forbidden");
    }

    @Test
    void bookmarksAreForOpenEntriesAtMost32AndStayWhenTheModGoes() {
        wolf();
        assertThat(code(guide.bookmark(ana.id(), "acme:wolf"))).isEqualTo("Guide.Locked");
        assertThat(code(guide.bookmark(ana.id(), "acme:nothing"))).isEqualTo("Guide.NotFound");
        assertThat(guide.bookmark(ana.id(), "acme:moon").isSuccess()).isTrue();
        assertThat(guide.bookmark(ana.id(), "acme:moon").isSuccess()).isTrue();
        assertThat(bookmarked).hasSize(1);

        guide.unlock(ana.id(), SEEN);
        guide.bookmark(ana.id(), "acme:wolf");
        guide.lock(ana.id(), SEEN);
        assertThat(guide.bookmarks(ana.id()))
                .as("a bookmark that is locked again is still listed; the page draws it as ???")
                .containsExactly("acme:moon", "acme:wolf");

        guide.unregister("acme", "acme:moons");
        assertThat(guide.bookmarks(ana.id())).isEmpty();
        wolf();
        assertThat(guide.bookmarks(ana.id())).containsExactly("acme:moon", "acme:wolf");

        assertThat(guide.unbookmark(ana.id(), "acme:moon").isSuccess()).isTrue();
        assertThat(code(guide.unbookmark(ana.id(), "acme:moon"))).isEqualTo("Guide.NotBookmarked");
        assertThat(guide.bookmarks(ana.id())).containsExactly("acme:wolf");
    }

    @Test
    void thirtyTwoBookmarksAreTheMostAndAnErrorNeverNamesAnId() {
        assertThat(guide.register("acme", chapterOf("acme", "big", 40)).isSuccess())
                .isTrue();
        for (int number = 0; number < 32; number++) {
            assertThat(guide.bookmark(ana.id(), "acme:big-" + number).isSuccess())
                    .isTrue();
        }

        Result<Void> last = guide.bookmark(ana.id(), "acme:big-33");

        assertThat(code(last)).isEqualTo("Guide.TooManyBookmarks");
        assertThat(last.error().description()).doesNotContain("acme");
        assertThat(code(guide.bookmark(ana.id(), "acme:nothing"))).isEqualTo("Guide.NotFound");
        assertThat(guide.bookmark(ana.id(), "acme:nothing").error().description())
                .doesNotContain("acme")
                .doesNotContain("nothing");
    }

    @Test
    void theCountOfAChapterGoesUpWithUnlockingAndNotWithReading() {
        wolf();
        GuideService service = service(GuideService.class);

        assertThat(service.progress(ana.id(), "acme:moons")).contains(new GuideProgress(1, 2));

        guide.unlock(ana.id(), SEEN);
        assertThat(service.progress(ana.id(), "acme:moons")).contains(new GuideProgress(2, 2));
        assertThat(service.progress(bob.id(), "acme:moons")).contains(new GuideProgress(1, 2));

        service.remember(ana.id(), "acme:moon");
        service.remember(ana.id(), "acme:wolf");
        assertThat(guide.lastRead(ana.id())).contains("acme:wolf");
        assertThat(service.progress(ana.id(), "acme:moons"))
                .as("reading an entry never changes x")
                .contains(new GuideProgress(2, 2));
        assertThat(service.progress(ana.id(), "acme:none")).isEmpty();
    }

    @Test
    void anAdminCanSwitchOneModsChaptersOffAndOn() {
        wolf();
        guide.register("beta", chapter("beta:b", entry("beta:one")));
        guide.bookmark(ana.id(), "acme:moon");
        GuideService service = service(GuideService.class);

        off("ACME, nothing");

        assertThat(guide.chapters()).extracting(GuideChapter::id).containsExactly("beta:b");
        assertThat(guide.entry("acme:moon")).isEmpty();
        assertThat(guide.bookmarks(ana.id())).isEmpty();
        assertThat(code(guide.bookmark(ana.id(), "acme:moon"))).isEqualTo("Guide.NotFound");
        assertThat(service.progress(ana.id(), "acme:moons")).isEmpty();
        assertThat(guide.unlock(ana.id(), SEEN).isSuccess())
                .as("keys are still taken")
                .isTrue();

        off("");

        assertThat(guide.chapters()).hasSize(2);
        assertThat(guide.bookmarks(ana.id())).containsExactly("acme:moon");
        assertThat(guide.unlocked(ana.id())).containsExactly(SEEN);
    }

    @Test
    void theSwitchIsAnAdminSettingOnTheGuideCategory() {
        var setting =
                ControlCoreApi.get().settings().read(SettingId.of("controlcore:guide-off-mods"), Optional.empty());
        assertThat(setting.isSuccess()).isTrue();
    }

    void off(String mods) {
        assertThat(ControlCoreApi.get()
                        .settings()
                        .write(SettingId.of("controlcore:guide-off-mods"), Optional.empty(), mods)
                        .isSuccess())
                .isTrue();
    }

    @SuppressWarnings("unused")
    private static Set<String> none() {
        return Set.of();
    }
}
