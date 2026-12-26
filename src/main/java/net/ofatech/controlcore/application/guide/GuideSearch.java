package net.ofatech.controlcore.application.guide;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuideHit;
import net.ofatech.controlcore.domain.model.guide.GuidePart;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Searches what a player can read. The words of every entry are prepared once per language, lower case and without
 * accents, away from the world threads. Every change of a chapter makes a new content snapshot, and the prepared text
 * belongs to one snapshot, so a search on newer content never uses it; the old text is let go at that search. A
 * player's locks are applied to the prepared text at search time, part by part, and a hint is not in it at all.
 */
public final class GuideSearch {

    static final int MIN_LENGTH = 2;
    static final int MAX_QUERY = 100;
    static final int MAX_HITS = 30;

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    /** One entry as it is searched in one language. */
    private record Prepared(
            GuideEntry entry,
            GuideChapter chapter,
            String title,
            String chapterTitle,
            String titleWords,
            List<String> partWords) {}

    /** What was prepared for one version of the content. */
    private static final class Built {
        private final GuideContent.Snapshot content;
        private final Map<String, CompletableFuture<List<Prepared>>> languages = new HashMap<>();

        private Built(GuideContent.Snapshot content) {
            this.content = content;
        }
    }

    private final GuideContent content;
    private final GuideLocks locks;
    private final GuideSettings settings;
    private final Texts texts;
    private final Players players;
    private final Log log;
    private Built built;

    public GuideSearch(
            GuideContent content, GuideLocks locks, GuideSettings settings, Texts texts, Players players, Log log) {
        this.content = content;
        this.locks = locks;
        this.settings = settings;
        this.texts = texts;
        this.players = players;
        this.log = log;
    }

    /** Lower case, no accents, one space between words. */
    static String words(String text) {
        String plain =
                MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("");
        return SPACES.matcher(plain.toLowerCase(Locale.ROOT)).replaceAll(" ").strip();
    }

    /**
     * Searches for a player.
     *
     * @param player who searches; their language and their locks decide what is found
     * @param query the words; at least 2 characters, cut at 100
     * @return the entries found, at most 30, titles first, then in the order of the chapters
     */
    public CompletableFuture<Result<List<GuideHit>>> search(PlayerId player, String query) {
        String wanted = words(query == null ? "" : query);
        if (wanted.length() < MIN_LENGTH) {
            return CompletableFuture.completedFuture(Result.failure(Error.validation(
                    "Guide.QueryTooShort",
                    Text.key("controlcore.errors.guide.query_too_short", "Type at least 2 letters to search."))));
        }
        String needle = wanted.length() > MAX_QUERY ? wanted.substring(0, MAX_QUERY) : wanted;
        String language = Texts.supported(players.language(player).orElse(Texts.ENGLISH));
        GuideContent.Snapshot snapshot = content.snapshot();
        CompletableFuture<List<Prepared>> ready = prepared(snapshot, language);
        return ready.handle((list, failure) -> {
            if (failure != null) {
                return Result.<List<GuideHit>>failure(Error.validation(
                        "Guide.SearchFailed",
                        Text.key("controlcore.errors.guide.search_failed", "The Guide search is not available now.")));
            }
            return Result.success(find(player, needle, list));
        });
    }

    private synchronized CompletableFuture<List<Prepared>> prepared(GuideContent.Snapshot snapshot, String language) {
        if (built == null || built.content != snapshot) {
            built = new Built(snapshot);
        }
        Built mine = built;
        CompletableFuture<List<Prepared>> known = mine.languages.get(language);
        if (known != null) {
            return known;
        }
        // The searches wait on this gate, which is in the map before the build starts. It is opened after a failure
        // was written to the log once and the build dropped, so every waiting search fails together and the next one
        // tries again.
        CompletableFuture<List<Prepared>> gate = new CompletableFuture<>();
        mine.languages.put(language, gate);
        CompletableFuture.supplyAsync(() -> prepare(snapshot, language), GuideSearch::run)
                .whenComplete((list, failure) -> {
                    if (failure != null) {
                        failed(mine, language, failure);
                        gate.completeExceptionally(failure);
                    } else {
                        gate.complete(list);
                    }
                });
        return gate;
    }

    private synchronized void failed(Built mine, String language, Throwable failure) {
        mine.languages.remove(language);
        log.warn("Guide: the search text could not be prepared: " + failure);
    }

    private static void run(Runnable job) {
        Thread.ofVirtual().name("controlcore-guide-search").start(job);
    }

    private List<Prepared> prepare(GuideContent.Snapshot snapshot, String language) {
        Translator tr = texts.forLanguage(language);
        List<Prepared> all = new ArrayList<>();
        for (GuideChapter chapter : snapshot.ordered()) {
            String chapterTitle = tr.translate(chapter.title());
            for (GuideEntry entry : chapter.entries()) {
                String title = tr.translate(entry.title());
                List<String> parts = new ArrayList<>(entry.parts().size());
                for (GuidePart part : entry.parts()) {
                    String text = tr.translate(part.text());
                    parts.add(
                            words(part.kind() == GuidePart.Kind.FACT ? text + " " + tr.translate(part.value()) : text));
                }
                all.add(new Prepared(entry, chapter, title, chapterTitle, words(title), List.copyOf(parts)));
            }
        }
        return List.copyOf(all);
    }

    private List<GuideHit> find(PlayerId player, String needle, List<Prepared> prepared) {
        Set<String> held = locks.held(
                player,
                prepared.stream().map(found -> found.chapter().mod()).collect(java.util.stream.Collectors.toSet()));
        Map<String, Boolean> off = new HashMap<>();
        List<GuideHit> inTitle = new ArrayList<>();
        List<GuideHit> inParts = new ArrayList<>();
        for (Prepared found : prepared) {
            if (inTitle.size() >= MAX_HITS) {
                break;
            }
            GuideEntry entry = found.entry();
            if (off.computeIfAbsent(found.chapter().mod(), settings::off) || !open(held, entry.unlockKey())) {
                continue;
            }
            GuideHit hit = new GuideHit(entry.id(), found.chapter().id(), found.title(), found.chapterTitle());
            if (found.titleWords().contains(needle)) {
                inTitle.add(hit);
            } else if (inParts.size() < MAX_HITS && partMatches(held, entry, found.partWords(), needle)) {
                inParts.add(hit);
            }
        }
        List<GuideHit> hits = new ArrayList<>(inTitle);
        hits.addAll(inParts);
        return List.copyOf(hits.subList(0, Math.min(MAX_HITS, hits.size())));
    }

    private static boolean partMatches(Set<String> held, GuideEntry entry, List<String> words, String needle) {
        for (int n = 0; n < words.size(); n++) {
            if (open(held, entry.parts().get(n).unlockKey()) && words.get(n).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static boolean open(Set<String> held, Optional<String> key) {
        return key.isEmpty() || held.contains(key.get());
    }
}
