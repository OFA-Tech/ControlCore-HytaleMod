package net.ofatech.controlcore.application.guide;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuideIds;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** What mods registered. A change swaps the whole snapshot, so reading takes no lock. */
public final class GuideContent {

    static final int CHAPTERS_PER_MOD = 20;
    static final int ENTRIES_PER_MOD = 500;
    static final int PARTS_PER_ENTRY = 40;
    static final int CHAPTERS_IN_ALL = 100;
    static final int ENTRIES_IN_ALL = 2_000;

    /** The registered chapters and where each entry is. A new one is made for every change. */
    public record Snapshot(
            List<GuideChapter> ordered, Map<String, GuideChapter> chapters, Map<String, Placed> entries) {}

    /** An entry and the chapter that holds it. */
    public record Placed(GuideEntry entry, GuideChapter chapter) {}

    private static final Snapshot EMPTY = new Snapshot(List.of(), Map.of(), Map.of());

    private final Log log;
    private final Set<String> told = ConcurrentHashMap.newKeySet();
    private final List<Runnable> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile Snapshot current = EMPTY;

    public GuideContent(Log log) {
        this.log = log;
    }

    public Snapshot snapshot() {
        return current;
    }

    public synchronized Result<Void> register(String modId, GuideChapter chapter) {
        String mod = mod(modId);
        Guard.notNull(chapter, "chapter");
        if (!chapter.mod().equals(mod)) {
            return wrongMod(mod, chapter.id());
        }
        for (GuideEntry entry : chapter.entries()) {
            if (!entry.mod().equals(mod)) {
                return wrongMod(mod, entry.id());
            }
        }
        Snapshot before = current;
        Set<String> ids = new HashSet<>();
        for (GuideEntry entry : chapter.entries()) {
            Placed other = before.entries().get(entry.id());
            boolean twice = !ids.add(entry.id())
                    || (other != null && !other.chapter().id().equals(chapter.id()));
            if (twice) {
                return refuse(
                        mod,
                        "DuplicateEntry",
                        "controlcore.errors.guide.duplicate_entry",
                        "{id} is already in the Guide, so {chapter} was not added.",
                        "id",
                        entry.id(),
                        "chapter",
                        chapter.id());
            }
            if (entry.parts().size() > PARTS_PER_ENTRY) {
                return refuse(
                        mod,
                        "TooManyParts",
                        "controlcore.errors.guide.too_many_parts",
                        "{id} has more than {limit} parts, so {chapter} was not added.",
                        "id",
                        entry.id(),
                        "limit",
                        PARTS_PER_ENTRY,
                        "chapter",
                        chapter.id());
            }
        }
        int modChapters = 1;
        int modEntries = chapter.entries().size();
        int allChapters = 1;
        int allEntries = chapter.entries().size();
        for (GuideChapter old : before.chapters().values()) {
            if (old.id().equals(chapter.id())) {
                continue;
            }
            allChapters++;
            allEntries += old.entries().size();
            if (old.mod().equals(mod)) {
                modChapters++;
                modEntries += old.entries().size();
            }
        }
        if (modChapters > CHAPTERS_PER_MOD) {
            return refuse(
                    mod,
                    "TooManyChapters",
                    "controlcore.errors.guide.too_many_chapters",
                    "{mod} already has {limit} chapters in the Guide, so {id} was not added.",
                    "mod",
                    mod,
                    "limit",
                    CHAPTERS_PER_MOD,
                    "id",
                    chapter.id());
        }
        if (modEntries > ENTRIES_PER_MOD) {
            return refuse(
                    mod,
                    "TooManyEntries",
                    "controlcore.errors.guide.too_many_entries",
                    "{mod} would have more than {limit} entries in the Guide, so {id} was not added.",
                    "mod",
                    mod,
                    "limit",
                    ENTRIES_PER_MOD,
                    "id",
                    chapter.id());
        }
        if (allChapters > CHAPTERS_IN_ALL) {
            return refuse(
                    mod,
                    "TooManyChaptersInAll",
                    "controlcore.errors.guide.too_many_chapters_all",
                    "The Guide already has {limit} chapters from all mods, so {id} from {mod} was not added. The order mods load in decides which one is left out.",
                    "mod",
                    mod,
                    "limit",
                    CHAPTERS_IN_ALL,
                    "id",
                    chapter.id());
        }
        if (allEntries > ENTRIES_IN_ALL) {
            return refuse(
                    mod,
                    "TooManyEntriesInAll",
                    "controlcore.errors.guide.too_many_entries_all",
                    "The Guide would have more than {limit} entries from all mods, so {id} from {mod} was not added. The order mods load in decides which one is left out.",
                    "mod",
                    mod,
                    "limit",
                    ENTRIES_IN_ALL,
                    "id",
                    chapter.id());
        }
        Map<String, GuideChapter> chapters = new LinkedHashMap<>(before.chapters());
        chapters.put(chapter.id(), chapter);
        swap(chapters);
        return Result.success();
    }

    public synchronized Result<Void> unregister(String modId, String chapterId) {
        String mod = mod(modId);
        String id = GuideIds.of(chapterId, "chapter id");
        if (!GuideIds.mod(id).equals(mod)) {
            return wrongMod(mod, id);
        }
        Map<String, GuideChapter> chapters = new LinkedHashMap<>(current.chapters());
        if (chapters.remove(id) == null) {
            return Result.failure(Error.notFound(
                    "Guide.NotFound", Text.key("controlcore.errors.guide.no_chapter", "There is no such chapter.")));
        }
        swap(chapters);
        return Result.success();
    }

    private void swap(Map<String, GuideChapter> chapters) {
        List<GuideChapter> ordered = chapters.values().stream()
                .sorted(Comparator.comparingInt(GuideChapter::order).thenComparing(GuideChapter::id))
                .toList();
        Map<String, GuideChapter> byId = new LinkedHashMap<>();
        Map<String, Placed> entries = new LinkedHashMap<>();
        for (GuideChapter chapter : ordered) {
            byId.put(chapter.id(), chapter);
            chapter.entries().forEach(entry -> entries.put(entry.id(), new Placed(entry, chapter)));
        }
        current = new Snapshot(List.copyOf(ordered), Map.copyOf(byId), Map.copyOf(entries));
        listeners.forEach(Runnable::run);
    }

    /** Runs when a chapter was added, replaced or taken away, with the content lock held: do no more than drop things. */
    void onChange(Runnable listener) {
        listeners.add(listener);
    }

    private static String mod(String modId) {
        Guard.notBlank(modId, "modId");
        String mod = modId.strip().toLowerCase(Locale.ROOT);
        try {
            GuideIds.of(mod + ":x", "mod id");
        } catch (DomainException e) {
            throw new DomainException("Not a mod id: " + modId);
        }
        return mod;
    }

    private static <T> Result<T> wrongMod(String mod, String id) {
        return Result.failure(Error.validation(
                "Guide.WrongMod",
                Text.key("controlcore.errors.guide.wrong_mod", "{id} does not start with {mod}:, so it was not added.")
                        .with("id", id, "mod", mod)));
    }

    /** Logs a refusal once for each mod and limit, so Health says what happened without filling the log. */
    private <T> Result<T> refuse(String mod, String code, String key, String english, Object... values) {
        Text text = Text.key(key, english).with(values);
        if (told.add(mod + "/" + code)) {
            log.warn("Guide: " + text.fallbackText());
        }
        return Result.failure(Error.validation("Guide." + code, text));
    }
}
