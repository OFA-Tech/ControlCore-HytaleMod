package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.GuideApi;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuideHit;
import net.ofatech.controlcore.domain.model.guide.GuidePart;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Searching the Guide: what a player's locks hide, the language, and when the prepared text is built or dropped. */
class GuideSearchRuntimeTest extends RuntimeTestBase {

    /** A key that exists in all three languages, so the text differs by language. */
    static final String KEY = "controlcore.errors.guide.no_entry";

    static final Text KEYED = Text.key(KEY, "That entry is not in the Guide.");
    static final String SEEN = "acme:seen";

    GuideApi guide;
    PlayerInfo ana;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        guide = ControlCoreApi.get().guide();
        ana = platform.players.join("Ana");
    }

    static GuideEntry entry(String id, String title, GuidePart... parts) {
        return GuideEntry.of(id, Text.of(title), List.of(parts));
    }

    static GuidePart say(String text) {
        return GuidePart.paragraph(Text.of(text));
    }

    void register(GuideChapter... chapters) {
        for (GuideChapter chapter : chapters) {
            assertThat(guide.register(chapter.mod(), chapter).isSuccess()).isTrue();
        }
    }

    static GuideChapter chapter(String id, GuideEntry... entries) {
        return GuideChapter.of(id, Text.of("Chapter " + id), List.of(entries));
    }

    List<GuideHit> hits(String query) {
        return hitsFor(ana, query);
    }

    List<GuideHit> hitsFor(PlayerInfo player, String query) {
        Result<List<GuideHit>> result =
                guide.search(player.id(), query).orTimeout(10, TimeUnit.SECONDS).join();
        assertThat(result.isSuccess()).as("%s", result).isTrue();
        return result.value();
    }

    List<String> ids(String query) {
        return hits(query).stream().map(GuideHit::entryId).toList();
    }

    @Test
    void aTitleAndAPartAreFoundWithoutCaseOrAccents() {
        register(chapter(
                "acme:moons",
                entry("acme:moon", "L\u00faa Cheia", say("It is round.")),
                entry("acme:wolf", "Wolf", say("It HOWLS at the m\u00f3on."))));

        assertThat(ids("LUA")).containsExactly("acme:moon");
        assertThat(ids("l\u00fa")).containsExactly("acme:moon");
        assertThat(ids("howls at")).containsExactly("acme:wolf");
        assertThat(ids("  howls   AT  ")).containsExactly("acme:wolf");
        assertThat(ids("moon")).containsExactly("acme:wolf");
        assertThat(ids("zzz")).isEmpty();
        GuideHit hit = hits("lua").getFirst();
        assertThat(hit.title()).isEqualTo("L\u00faa Cheia");
        assertThat(hit.chapterId()).isEqualTo("acme:moons");
        assertThat(hit.chapterTitle()).isEqualTo("Chapter acme:moons");
    }

    @Test
    void aTextWrittenWithCombiningAccentsMatchesTheSameWordWritten() {
        register(chapter("acme:moons", entry("acme:moon", "Lu\u0301a")));

        assertThat(ids("l\u00faa")).containsExactly("acme:moon");
        assertThat(ids("lua")).containsExactly("acme:moon");
    }

    @Test
    void aFactIsFoundByItsLabelAndByItsValue() {
        register(
                chapter("acme:moons", entry("acme:wolf", "Wolf", GuidePart.fact(Text.of("Health"), Text.of("forty")))));

        assertThat(ids("health")).containsExactly("acme:wolf");
        assertThat(ids("forty")).containsExactly("acme:wolf");
    }

    @Test
    void aLockedEntryIsNeverFoundByItsTitleOrItsPartsOrItsHintUntilItIsUnlocked() {
        register(chapter(
                "acme:moons",
                entry("acme:moon", "Moon", say("Round.")),
                entry("acme:wolf", "Wolf", say("Howls at night."))
                        .lockedBy(SEEN)
                        .withHint(Text.of("Look for something furry"))));

        assertThat(ids("wolf")).isEmpty();
        assertThat(ids("howls")).isEmpty();
        assertThat(ids("furry")).as("a hint is never searched").isEmpty();
        assertThat(ids("moon")).containsExactly("acme:moon");

        guide.unlock(ana.id(), SEEN);

        assertThat(ids("wolf")).containsExactly("acme:wolf");
        assertThat(ids("howls")).containsExactly("acme:wolf");
        assertThat(ids("furry")).isEmpty();

        guide.lock(ana.id(), SEEN);

        assertThat(ids("wolf")).isEmpty();
    }

    @Test
    void aLockedPartOfAnOpenEntryIsNeverFoundButTheOtherPartsAre() {
        register(chapter(
                "acme:moons",
                entry(
                        "acme:wolf",
                        "Wolf",
                        say("Howls at night."),
                        say("Weak against silver.").lockedBy(SEEN))));

        assertThat(ids("howls")).containsExactly("acme:wolf");
        assertThat(ids("silver")).isEmpty();

        guide.unlock(ana.id(), SEEN);

        assertThat(ids("silver")).containsExactly("acme:wolf");
    }

    @Test
    void oneMansKeysDoNotOpenAnotherPlayersSearch() {
        PlayerInfo bob = platform.players.join("Bob");
        register(chapter("acme:moons", entry("acme:wolf", "Wolf").lockedBy(SEEN)));
        guide.unlock(ana.id(), SEEN);

        assertThat(hitsFor(ana, "wolf")).hasSize(1);
        assertThat(hitsFor(bob, "wolf")).isEmpty();
    }

    @Test
    void aQueryOfLessThanTwoCharactersIsRefused() {
        register(chapter("acme:moons", entry("acme:moon", "Moon")));

        for (String query : new String[] {"", " ", "m", "  m  ", "\u0301"}) {
            Result<List<GuideHit>> result = guide.search(ana.id(), query).join();
            assertThat(result.isFailure()).as("'%s'", query).isTrue();
            assertThat(result.error().code()).isEqualTo("Guide.QueryTooShort");
        }
        assertThat(ids("mo")).containsExactly("acme:moon");
    }

    @Test
    void aVeryLongQueryIsCutNotRefused() {
        register(chapter("acme:moons", entry("acme:moon", "Moon")));

        assertThat(guide.search(ana.id(), "moon" + "x".repeat(5_000)).join().isSuccess())
                .isTrue();
    }

    @Test
    void atMost30ResultsAreGivenAndTitlesComeBeforeParts() {
        GuideEntry[] entries = IntStream.range(0, 50)
                .mapToObj(n -> entry("acme:e" + n, n < 40 ? "Plain " + n : "Star " + n, say("A star " + n)))
                .toArray(GuideEntry[]::new);
        register(chapter("acme:sky", entries));

        List<String> found = ids("star");

        assertThat(found).hasSize(30);
        assertThat(found.subList(0, 10))
                .as("the ten with the word in the title come first")
                .allMatch(id -> {
                    int number = Integer.parseInt(id.substring("acme:e".length()));
                    return number >= 40;
                });
    }

    @Test
    void theResultsFollowTheChapterOrderAndNotTheOrderTheyWereAdded() {
        guide.register("acme", chapter("acme:b", entry("acme:b1", "Moon b")).withOrder(2));
        guide.register("acme", chapter("acme:a", entry("acme:a1", "Moon a")).withOrder(1));

        assertThat(ids("moon")).containsExactly("acme:a1", "acme:b1");
    }

    @Test
    void theTextIsSearchedInThePlayersLanguageAndFallsBackToEnglish() {
        PlayerInfo rui = platform.players.join("Rui");
        PlayerInfo eva = platform.players.join("Eva");
        PlayerInfo luc = platform.players.join("Luc");
        platform.players.languages.put(rui.id(), "pt-BR");
        platform.players.languages.put(eva.id(), "es-ES");
        platform.players.languages.put(luc.id(), "fr-FR");
        register(chapter(
                "acme:moons",
                new GuideEntry("acme:moon", KEYED, Optional.empty(), Optional.empty(), Optional.empty(), List.of())));

        assertThat(hitsFor(ana, "guide")).hasSize(1);
        assertThat(hitsFor(ana, "guia")).isEmpty();
        assertThat(hitsFor(rui, "guia")).hasSize(1);
        assertThat(hitsFor(rui, "nao esta no")).as("no accents needed").hasSize(1);
        assertThat(hitsFor(rui, "guide")).isEmpty();
        assertThat(hitsFor(eva, "gu\u00eda")).hasSize(1);
        assertThat(hitsFor(eva, "esa entrada")).hasSize(1);
        assertThat(hitsFor(luc, "guide"))
                .as("a language with no file falls back to English")
                .hasSize(1);
        assertThat(hitsFor(luc, "guia")).isEmpty();
        assertThat(hitsFor(rui, "guia").getFirst().title()).isEqualTo("Essa entrada n\u00e3o est\u00e1 no Guia.");
    }

    @Test
    void aLanguageOfTheSameFamilyUsesTheFileWeHave() {
        PlayerInfo pt = platform.players.join("Tiago");
        platform.players.languages.put(pt.id(), "pt-PT");
        register(chapter(
                "acme:moons",
                new GuideEntry("acme:moon", KEYED, Optional.empty(), Optional.empty(), Optional.empty(), List.of())));

        assertThat(hitsFor(pt, "guia")).hasSize(1);
    }

    @Test
    void thePreparedTextIsBuiltOnceAndOffTheThreadThatAsked() {
        List<String> lookups = new CopyOnWriteArrayList<>();
        List<Thread> threads = new CopyOnWriteArrayList<>();
        platform.onTranslationLookup = key -> {
            if (key.endsWith(KEY)) {
                lookups.add(key);
                threads.add(Thread.currentThread());
            }
        };
        register(chapter(
                "acme:moons",
                new GuideEntry("acme:moon", KEYED, Optional.empty(), Optional.empty(), Optional.empty(), List.of())));

        hits("guide");
        int built = lookups.size();
        hits("entry");
        hits("guide");

        assertThat(built).isPositive();
        assertThat(lookups).as("the second and third search translate nothing").hasSize(built);
        assertThat(threads).doesNotContain(Thread.currentThread());
    }

    @Test
    void aSearchThatArrivesWhileTheTextIsBuiltIsAnsweredWhenItIsReady() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        platform.onTranslationLookup = key -> {
            if (key.endsWith(KEY)) {
                inside.countDown();
                try {
                    go.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        register(chapter(
                "acme:moons",
                new GuideEntry("acme:moon", KEYED, Optional.empty(), Optional.empty(), Optional.empty(), List.of())));

        CompletableFuture<Result<List<GuideHit>>> first = guide.search(ana.id(), "guide");
        assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Result<List<GuideHit>>> second = guide.search(ana.id(), "entry");

        assertThat(first.isDone()).as("the caller was not held up").isFalse();
        assertThat(second.isDone()).isFalse();
        go.countDown();
        assertThat(first.get(10, TimeUnit.SECONDS).value()).hasSize(1);
        assertThat(second.get(10, TimeUnit.SECONDS).value()).hasSize(1);
    }

    @Test
    void whenAChapterChangesTheNextSearchSeesTheNewContentAndTheTextIsBuiltAgain() {
        AtomicInteger lookups = new AtomicInteger();
        platform.onTranslationLookup = key -> {
            if (key.endsWith(KEY)) {
                lookups.incrementAndGet();
            }
        };
        register(chapter(
                "acme:moons",
                new GuideEntry("acme:moon", KEYED, Optional.empty(), Optional.empty(), Optional.empty(), List.of())));
        assertThat(ids("guide")).containsExactly("acme:moon");
        int first = lookups.get();
        assertThat(ids("guide")).containsExactly("acme:moon");
        assertThat(lookups.get()).isEqualTo(first);

        register(chapter("acme:moons", entry("acme:comet", "Comet")));

        assertThat(ids("guide")).isEmpty();
        assertThat(ids("comet")).containsExactly("acme:comet");
        assertThat(guide.unregister("acme", "acme:moons").isSuccess()).isTrue();
        assertThat(ids("comet")).isEmpty();
        register(chapter(
                "acme:moons",
                new GuideEntry("acme:moon", KEYED, Optional.empty(), Optional.empty(), Optional.empty(), List.of())));
        assertThat(ids("guide")).containsExactly("acme:moon");
        assertThat(lookups.get()).as("built again after each change").isGreaterThan(first);
    }

    @Test
    void textThatCouldNotBePreparedIsAnsweredAsFailedAndTriedAgainAtTheNextSearch() {
        AtomicInteger calls = new AtomicInteger();
        platform.onTranslationLookup = key -> {
            if (key.endsWith(KEY) && calls.incrementAndGet() == 1) {
                throw new IllegalStateException("translations are down");
            }
        };
        register(chapter(
                "acme:moons",
                new GuideEntry("acme:moon", KEYED, Optional.empty(), Optional.empty(), Optional.empty(), List.of())));

        Result<List<GuideHit>> failed = guide.search(ana.id(), "guide").join();

        assertThat(failed.isFailure()).isTrue();
        assertThat(failed.error().code()).isEqualTo("Guide.SearchFailed");
        assertThat(ids("guide")).as("the next search builds the text again").containsExactly("acme:moon");
    }

    @Test
    void searchesThatWaitForOneFailedBuildAllFailButOnlyOneWarningIsLogged() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        platform.onTranslationLookup = key -> {
            if (key.endsWith(KEY) && calls.incrementAndGet() == 1) {
                inside.countDown();
                try {
                    go.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                throw new IllegalStateException("translations are down");
            }
        };
        register(chapter(
                "acme:moons",
                new GuideEntry("acme:moon", KEYED, Optional.empty(), Optional.empty(), Optional.empty(), List.of())));

        CompletableFuture<Result<List<GuideHit>>> first = guide.search(ana.id(), "guide");
        assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Result<List<GuideHit>>> second = guide.search(ana.id(), "entry");
        CompletableFuture<Result<List<GuideHit>>> third = guide.search(ana.id(), "that");
        go.countDown();

        for (CompletableFuture<Result<List<GuideHit>>> waiting : List.of(first, second, third)) {
            Result<List<GuideHit>> answer = waiting.get(10, TimeUnit.SECONDS);
            assertThat(answer.isFailure()).isTrue();
            assertThat(answer.error().code()).isEqualTo("Guide.SearchFailed");
        }
        assertThat(platform.log.lines.stream()
                        .filter(line -> line.contains("could not be prepared"))
                        .count())
                .as("one warning for the build that failed, not one for each search waiting on it")
                .isEqualTo(1);
    }

    @Test
    void aSearchStartedFromTheAnswerOfAFailedOneBuildsTheTextAgain() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch attached = new CountDownLatch(1);
        platform.onTranslationLookup = key -> {
            if (key.endsWith(KEY) && calls.incrementAndGet() == 1) {
                try {
                    attached.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                throw new IllegalStateException("translations are down");
            }
        };
        register(chapter(
                "acme:moons",
                new GuideEntry("acme:moon", KEYED, Optional.empty(), Optional.empty(), Optional.empty(), List.of())));

        CompletableFuture<Result<List<GuideHit>>> again =
                guide.search(ana.id(), "guide").thenCompose(failed -> guide.search(ana.id(), "guide"));
        attached.countDown();

        Result<List<GuideHit>> answer = again.get(10, TimeUnit.SECONDS);
        assertThat(answer.isSuccess())
                .as("the failed build was dropped before the first search was answered: %s", answer)
                .isTrue();
        assertThat(answer.value()).hasSize(1);
    }

    @Test
    void aModThatAnAdminSwitchedOffIsNotSearched() {
        register(
                chapter("acme:moons", entry("acme:moon", "Moon")),
                chapter("beta:suns", entry("beta:sun", "Moonlit sun")));
        assertThat(ids("moon")).containsExactlyInAnyOrder("acme:moon", "beta:sun");

        assertThat(ControlCoreApi.get()
                        .settings()
                        .write(SettingId.of("controlcore:guide-off-mods"), Optional.empty(), "ACME")
                        .isSuccess())
                .isTrue();

        assertThat(ids("moon")).containsExactly("beta:sun");
    }

    @Test
    void anActingHandleSearchesOnlyForTheActingPlayer() {
        PlayerInfo bob = platform.players.join("Bob");
        register(chapter("acme:moons", entry("acme:wolf", "Wolf").lockedBy(SEEN)));
        guide.unlock(ana.id(), SEEN);

        GuideApi asBob = guide.actingFor(bob.id());
        GuideApi asAna = guide.actingFor(ana.id());

        assertThat(asAna.search(ana.id(), "wolf").join().value()).hasSize(1);
        assertThat(asBob.search(ana.id(), "wolf").join().value())
                .as("another player's locks are never used for a search")
                .isEmpty();
        assertThat(asBob.search(bob.id(), "wolf").join().value()).isEmpty();
    }

    @Test
    void aSearchAtTheTotalLimitIsFastOnceTheTextIsBuilt() {
        for (int mod = 0; mod < 4; mod++) {
            String id = "m" + mod;
            GuideEntry[] entries = IntStream.range(0, 500)
                    .mapToObj(n -> new GuideEntry(
                            id + ":e" + n,
                            Text.of("Entry " + n),
                            Optional.empty(),
                            Optional.empty(),
                            Optional.empty(),
                            IntStream.range(0, 40)
                                    .mapToObj(p ->
                                            say("Part " + p + " of the entry number " + n + " and some more words"))
                                    .toList()))
                    .toArray(GuideEntry[]::new);
            assertThat(guide.register(id, chapter(id + ":c", entries)).isSuccess())
                    .isTrue();
        }
        long build = System.nanoTime();
        assertThat(ids("some more words")).hasSize(30);
        assertThat(ids("entry number 499 and")).hasSize(4);
        long built = System.nanoTime() - build;

        long start = System.nanoTime();
        for (int n = 0; n < 20; n++) {
            hits("zzzz not there");
        }
        long each = (System.nanoTime() - start) / 20 / 1_000_000;

        System.out.println("GUIDE-SEARCH-MEASURE build+first=" + built / 1_000_000 + "ms, each later search worst case="
                + each + "ms, 2000 entries x 40 parts");
        assertThat(each)
                .as("a search that finds nothing, at the total limit, in ms")
                .isLessThan(1_000);
    }

    @SuppressWarnings("unused")
    private static final Object UNUSED = FakePlatform.class;
}
