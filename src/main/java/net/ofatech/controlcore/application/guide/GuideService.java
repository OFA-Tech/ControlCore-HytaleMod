package net.ofatech.controlcore.application.guide;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.GuideApi;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.domain.event.GuideBookmarksChanged;
import net.ofatech.controlcore.domain.event.GuideUnlocked;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuideHit;
import net.ofatech.controlcore.domain.model.guide.GuideIds;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(GuideApi.class)
public final class GuideService implements GuideApi {

    /** Bookmarks a player can have of entries that are listed now. */
    static final int BOOKMARKS = 32;
    /** Bookmarks kept in all, with those of entries that are gone or switched off. */
    static final int SAVED_BOOKMARKS = 96;

    private static final SaveFormat FORMAT = SaveFormat.version(1);
    private static final Pattern SAVED = Pattern.compile("\"([^\"\\\\]+)\"");

    private final GuideContent content;
    private final GuideLocks locks;
    private final GuideSettings settings;
    private final GuideSearch search;
    private final SavesService saves;
    private final EventPublisher publisher;
    private final ActingPlayers acting;
    private volatile BiFunction<PlayerId, Optional<String>, Result<Void>> opener =
            (player, entry) -> Result.failure(nothing());

    public GuideService(
            GuideContent content,
            GuideLocks locks,
            GuideSettings settings,
            GuideSearch search,
            SavesService saves,
            EventPublisher publisher,
            ActingPlayers acting) {
        this.content = content;
        this.locks = locks;
        this.settings = settings;
        this.search = search;
        this.saves = saves;
        this.publisher = publisher;
        this.acting = acting;
    }

    @Override
    public GuideApi actingFor(PlayerId player) {
        return new ActingGuide(this, acting.of(player));
    }

    @Override
    public Result<Void> register(String modId, GuideChapter chapter) {
        return content.register(modId, chapter);
    }

    @Override
    public Result<Void> unregister(String modId, String chapterId) {
        return content.unregister(modId, chapterId);
    }

    @Override
    public List<GuideChapter> chapters() {
        return content.snapshot().ordered().stream()
                .filter(chapter -> !settings.off(chapter.mod()))
                .toList();
    }

    @Override
    public Optional<GuideEntry> entry(String id) {
        return placed(id).map(GuideContent.Placed::entry);
    }

    private Optional<GuideContent.Placed> placed(String id) {
        String folded;
        try {
            folded = GuideIds.of(Guard.notBlank(id, "id"), "entry id");
        } catch (DomainException e) {
            return Optional.empty();
        }
        return Optional.ofNullable(content.snapshot().entries().get(folded))
                .filter(found -> !settings.off(found.chapter().mod()));
    }

    @Override
    public Result<Void> unlock(PlayerId player, String key) {
        return told(player, locks.give(Guard.notNull(player, "player"), key), key);
    }

    @Override
    public Result<Void> lock(PlayerId player, String key) {
        return locks.take(Guard.notNull(player, "player"), key).result();
    }

    /** The event goes out here, after the locks are free, because a listener may call the Guide again. */
    private Result<Void> told(PlayerId player, GuideLocks.Change change, String key) {
        if (change.changed()) {
            String folded = GuideIds.of(key, "unlock key");
            List<String> opened = content.snapshot().entries().values().stream()
                    .map(GuideContent.Placed::entry)
                    .filter(entry -> entry.unlockKey().filter(folded::equals).isPresent())
                    .map(GuideEntry::id)
                    .toList();
            publisher.publish(new GuideUnlocked(player, folded, opened));
        }
        return change.result();
    }

    @Override
    public Set<String> unlocked(PlayerId player) {
        return locks.held(
                Guard.notNull(player, "player"),
                content.snapshot().chapters().values().stream()
                        .map(GuideChapter::mod)
                        .collect(Collectors.toSet()));
    }

    /** Whether the player has this unlock key. */
    public boolean holds(PlayerId player, String key) {
        return locks.has(player, key);
    }

    /** Whether the player can open the entry now. */
    public boolean opens(PlayerId player, GuideEntry entry) {
        return entry.unlockKey().isEmpty()
                || locks.has(player, entry.unlockKey().get());
    }

    /** How many entries of a chapter the player can open, or empty when the chapter is not listed. */
    public Optional<GuideProgress> progress(PlayerId player, String chapterId) {
        return Optional.ofNullable(content.snapshot().chapters().get(chapterId))
                .filter(chapter -> !settings.off(chapter.mod()))
                .map(chapter -> new GuideProgress(
                        (int) chapter.entries().stream()
                                .filter(entry -> opens(player, entry))
                                .count(),
                        chapter.entries().size()));
    }

    @Override
    public CompletableFuture<Result<List<GuideHit>>> search(PlayerId player, String query) {
        return search.search(Guard.notNull(player, "player"), query);
    }

    @Override
    public Result<Void> bookmark(PlayerId player, String entryId) {
        Guard.notNull(player, "player");
        Optional<GuideEntry> entry = entry(entryId);
        if (entry.isEmpty()) {
            return Result.failure(Error.notFound(
                    "Guide.NotFound",
                    Text.key("controlcore.errors.guide.no_entry", "That entry is not in the Guide.")));
        }
        if (!opens(player, entry.get())) {
            return Result.failure(Error.forbidden(
                    "Guide.Locked",
                    Text.key(
                            "controlcore.errors.guide.locked",
                            "That entry is still locked, so it cannot be bookmarked.")));
        }
        return changeBookmarks(player, all -> {
            if (all.contains(entry.get().id())) {
                return Result.success(all);
            }
            if (all.stream().filter(id -> entry(id).isPresent()).count() >= BOOKMARKS) {
                return Result.failure(Error.validation(
                        "Guide.TooManyBookmarks",
                        Text.key(
                                        "controlcore.errors.guide.too_many_bookmarks",
                                        "You already have {max} bookmarks. Remove one first.")
                                .with("max", BOOKMARKS)));
            }
            List<String> next = new ArrayList<>(all);
            next.add(entry.get().id());
            // The ones that are not listed now stay saved so they come back with their entries, but only so many.
            for (Iterator<String> oldest = next.iterator(); next.size() > SAVED_BOOKMARKS && oldest.hasNext(); ) {
                if (entry(oldest.next()).isEmpty()) {
                    oldest.remove();
                }
            }
            return Result.success(next);
        });
    }

    @Override
    public Result<Void> unbookmark(PlayerId player, String entryId) {
        Guard.notNull(player, "player");
        String id;
        try {
            id = GuideIds.of(Guard.notBlank(entryId, "entryId"), "entry id");
        } catch (DomainException e) {
            id = "";
        }
        String removed = id;
        return changeBookmarks(player, all -> {
            List<String> next = new ArrayList<>(all);
            return next.remove(removed)
                    ? Result.success(next)
                    : Result.failure(Error.notFound(
                            "Guide.NotBookmarked",
                            Text.key(
                                    "controlcore.errors.guide.not_bookmarked",
                                    "That entry is not one of your bookmarks.")));
        });
    }

    @Override
    public List<String> bookmarks(PlayerId player) {
        return saved(player, "guide-bookmarks").stream()
                .filter(id -> entry(id).isPresent())
                .toList();
    }

    @Override
    public Optional<String> lastRead(PlayerId player) {
        return saved(player, "guide-last").stream()
                .filter(id -> entry(id).isPresent())
                .findFirst();
    }

    /** Why there is nothing to read: no mod has added a chapter. The screen and the commands say it the same way. */
    public static Error nothing() {
        return Error.unavailable(
                "Guide.Empty", Text.key("controlcore.errors.guide.empty", "No mod has added a guide yet."));
    }

    /** The entry a player means by an id or by the title of an entry that the player can open. */
    public Result<GuideEntry> find(PlayerId player, String words, Translator tr) {
        String wanted = Guard.notNull(words, "words").strip();
        Optional<GuideEntry> byId = entry(wanted).filter(found -> opens(player, found));
        if (byId.isPresent()) {
            return Result.success(byId.get());
        }
        List<GuideEntry> byTitle = chapters().stream()
                .flatMap(chapter -> chapter.entries().stream())
                .filter(found -> opens(player, found))
                .filter(found -> tr.translate(found.title()).equalsIgnoreCase(wanted))
                .toList();
        if (byTitle.size() > 1) {
            return Result.failure(Error.validation(
                    "Guide.Ambiguous",
                    Text.key(
                            "controlcore.errors.guide.ambiguous",
                            "More than one entry has that title. Use the Guide screen.")));
        }
        return byTitle.isEmpty()
                ? Result.failure(Error.notFound(
                        "Guide.NotFound",
                        Text.key("controlcore.errors.guide.no_entry", "That entry is not in the Guide.")))
                : Result.success(byTitle.getFirst());
    }

    /** Set once by the control panel, which this class cannot depend on. */
    public void opener(BiFunction<PlayerId, Optional<String>, Result<Void>> opens) {
        this.opener = opens;
    }

    @Override
    public Result<Void> open(PlayerId player, String entryId) {
        Guard.notNull(player, "player");
        Optional<GuideEntry> entry = entry(entryId);
        if (entry.isEmpty()) {
            return Result.failure(Error.notFound(
                    "Guide.NotFound",
                    Text.key("controlcore.errors.guide.no_entry", "That entry is not in the Guide.")));
        }
        // A locked entry is shown as locked and never stored as read.
        if (opens(player, entry.get())) {
            Result<Void> stored = remember(player, entry.get().id());
            if (stored.isFailure()) {
                return stored;
            }
        }
        return opener.apply(player, Optional.of(entry.get().id()));
    }

    /** Remembers the entry a player opened last. Nothing else is kept about reading. */
    public Result<Void> remember(PlayerId player, String entryId) {
        Guard.notNull(player, "player");
        String id = GuideIds.of(entryId, "entry id");
        synchronized (this) {
            if (saved(player, "guide-last").equals(List.of(id))) {
                return Result.success();
            }
            return save(player, "guide-last").write("[\"" + id + "\"]");
        }
    }

    /** The event is sent outside the lock, because a listener may change the bookmarks again. */
    private Result<Void> changeBookmarks(PlayerId player, Function<List<String>, Result<List<String>>> change) {
        Result<Void> saved;
        synchronized (this) {
            List<String> before = saved(player, "guide-bookmarks");
            Result<List<String>> after = change.apply(before);
            if (after.isSuccess() && after.value().equals(before)) {
                return Result.success();
            }
            saved = after.flatMap(next -> save(player, "guide-bookmarks")
                    .write(next.stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(",", "[", "]"))));
        }
        return saved.onSuccess(nothing -> publisher.publish(new GuideBookmarksChanged(player)));
    }

    private List<String> saved(PlayerId player, String name) {
        return save(player, name).read().stream()
                .flatMap(json -> SAVED.matcher(json).results())
                .map(found -> found.group(1))
                .toList();
    }

    private Save save(PlayerId player, String name) {
        return saves.player(Guard.notNull(player, "player"), "controlcore", name, FORMAT);
    }
}
