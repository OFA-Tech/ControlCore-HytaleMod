package net.ofatech.controlcore.application.hub;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import net.ofatech.controlcore.application.guide.GuideProgress;
import net.ofatech.controlcore.application.guide.GuideService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuideHit;
import net.ofatech.controlcore.domain.model.guide.GuidePart;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The Guide, for one open panel. Where the player is lives here, as a stack of what they opened, so Back, Previous and
 * Next are changes of this state and nothing is built for entries that are not on the screen. Element ids are opaque:
 * they never carry an entry id, which starts with the id of a mod.
 */
final class GuidePage {

    static final int PER_PAGE = 40;
    private static final int SEARCH_LENGTH = 40;

    private sealed interface Frame {}

    private record Home() implements Frame {}

    private record Chapter(String id, int page) implements Frame {}

    private record Entry(String id) implements Frame {}

    private record Bookmarks() implements Frame {}

    private enum Status {
        WAITING,
        DONE,
        FAILED
    }

    private record Search(String query, List<GuideHit> hits, Status status) implements Frame {}

    private final PlayerId player;
    private final GuideService guide;
    private final Consumer<PlayerId> redraw;
    private final Translator tr;
    private final List<Frame> stack = new ArrayList<>(List.of(new Home()));
    /** Changes with every move, so an answer that comes late knows the player has gone somewhere else. */
    private long moves;

    GuidePage(PlayerId player, GuideService guide, Consumer<PlayerId> redraw, Translator tr) {
        this.player = player;
        this.guide = guide;
        this.redraw = redraw;
        this.tr = tr;
    }

    /** Whether there is anything to read. A page for nothing is closed. */
    boolean mayOpen() {
        return !guide.chapters().isEmpty();
    }

    synchronized boolean canGoBack() {
        return stack.size() > 1;
    }

    synchronized void back() {
        if (stack.size() > 1) {
            stack.removeLast();
            moves++;
        }
    }

    /** Shows one entry on top of the chapters. A locked or missing one is shown as such. */
    synchronized void show(String entryId) {
        stack.clear();
        stack.add(new Home());
        Optional<GuideChapter> chapter = chapterHolding(entryId);
        chapter.ifPresent(held -> stack.add(new Chapter(held.id(), pageOf(held, entryId))));
        stack.add(new Entry(guide.entry(entryId).map(GuideEntry::id).orElse(entryId)));
        moves++;
    }

    private static int pageOf(GuideChapter chapter, String entryId) {
        return Math.max(0, indexOf(chapter.entries(), entryId)) / PER_PAGE;
    }

    synchronized HomePage.Shown read() {
        Map<String, Function<HubClick, HubReply>> actions = new HashMap<>();
        List<HubElement> elements = new ArrayList<>();
        switch (stack.getLast()) {
            case Home home -> home(elements, actions);
            case Chapter chapter -> chapter(chapter, elements, actions);
            case Entry entry -> entry(entry, elements, actions);
            case Bookmarks marks -> bookmarks(elements, actions);
            case Search found -> search(found, elements, actions);
        }
        return new HomePage.Shown(
                List.copyOf(elements),
                click -> Optional.ofNullable(actions.get(click.elementId()))
                        .map(action -> action.apply(click))
                        .orElseGet(HubReply::none));
    }

    // ---- Home

    private void home(List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        searchField(elements, actions, "");
        List<HubButton> row = new ArrayList<>();
        int marked = guide.bookmarks(player).size();
        row.add(HubButton.of(
                "bookmarks",
                Text.key("controlcore.guide.bookmarks", "Bookmarks ({count})").with("count", marked)));
        actions.put("bookmarks", click -> push(new Bookmarks()));
        guide.lastRead(player)
                .flatMap(guide::entry)
                .filter(entry -> guide.opens(player, entry))
                .ifPresent(entry -> {
                    row.add(HubButton.of(
                            "continue",
                            Text.key("controlcore.guide.continue", "Continue reading: {title}")
                                    .with("title", tr.translate(entry.title()))));
                    actions.put("continue", click -> enter(entry.id()));
                });
        elements.add(HubElement.Buttons.of("home-buttons", row.toArray(HubButton[]::new)));

        List<Card> cards = new ArrayList<>();
        for (GuideChapter chapter : guide.chapters()) {
            String id = "c:" + opaque(chapter.id());
            Card card = Card.of(id, chapter.title(), chapter.intro());
            Optional<GuideProgress> progress = guide.progress(player, chapter.id());
            if (progress.isPresent() && progress.get().open() < progress.get().all()) {
                card = card.withCorner(
                        Text.of(progress.get().open() + " / " + progress.get().all()));
            }
            cards.add(card.withButton(HubButton.of(id, open())));
            actions.put(id, click -> push(new Chapter(chapter.id(), 0)));
        }
        elements.add(CardGrid.of("chapters", cards));
    }

    // ---- One chapter

    private void chapter(Chapter at, List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        Optional<GuideChapter> found = chapterOf(at.id());
        if (found.isEmpty()) {
            gone(elements);
            return;
        }
        GuideChapter chapter = found.get();
        elements.add(HubElement.Heading.of("title", chapter.title()));
        if (!chapter.intro().fallbackText().isBlank()) {
            elements.add(HubElement.Paragraph.of("intro", chapter.intro()));
        }
        List<GuideEntry> all = chapter.entries();
        int pages = Math.max(1, (all.size() + PER_PAGE - 1) / PER_PAGE);
        int page = Math.min(at.page(), pages - 1);
        List<GuideEntry> shown = all.subList(page * PER_PAGE, Math.min(all.size(), (page + 1) * PER_PAGE));
        if (shown.isEmpty()) {
            elements.add(HubElement.Empty.of(
                    "none", Text.key("controlcore.guide.no_entries", "This chapter has no entries yet.")));
        }
        Optional<Text> group = Optional.empty();
        List<Card> cards = new ArrayList<>();
        int grids = 0;
        for (GuideEntry entry : shown) {
            if (!entry.group().equals(group)) {
                flush(elements, cards, grids++);
                group = entry.group();
                group.ifPresent(heading -> elements.add(HubElement.Heading.of("group:" + elements.size(), heading)));
            }
            boolean opens = guide.opens(player, entry);
            String id = "e:" + opaque(entry.id());
            Card card = opens
                    ? Card.of(id, entry.title(), Text.of(""))
                    : Card.of(id, locked(), entry.hint().orElse(Text.of("")));
            cards.add(card.withButton(HubButton.of(id, open())));
            actions.put(id, click -> enter(entry.id()));
        }
        flush(elements, cards, grids);
        if (pages > 1) {
            List<HubButton> row = new ArrayList<>();
            if (page > 0) {
                row.add(HubButton.of("page-previous", Text.key("controlcore.guide.previous_page", "Previous page")));
                actions.put("page-previous", click -> turn(at, page - 1));
            }
            if (page < pages - 1) {
                row.add(HubButton.of("page-next", Text.key("controlcore.guide.next_page", "Next page")));
                actions.put("page-next", click -> turn(at, page + 1));
            }
            elements.add(HubElement.Buttons.of("pages", row.toArray(HubButton[]::new)));
        }
    }

    private static void flush(List<HubElement> elements, List<Card> cards, int index) {
        if (!cards.isEmpty()) {
            elements.add(CardGrid.of("entries:" + index, cards));
            cards.clear();
        }
    }

    // ---- One entry

    private void entry(Entry at, List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        Optional<GuideEntry> found = guide.entry(at.id());
        Optional<GuideChapter> chapter = found.flatMap(entry -> chapterHolding(entry.id()));
        if (found.isEmpty() || chapter.isEmpty()) {
            gone(elements);
            return;
        }
        GuideEntry entry = found.get();
        boolean opens = guide.opens(player, entry);
        if (opens) {
            elements.add(HubElement.Heading.of("title", entry.title()));
            parts(entry, elements);
        } else {
            elements.add(HubElement.Heading.of("title", locked()));
            entry.hint().ifPresent(hint -> elements.add(HubElement.Paragraph.of("hint", hint)));
        }
        List<HubButton> row = new ArrayList<>();
        List<GuideEntry> around = chapter.get().entries();
        int index = indexOf(around, entry.id());
        if (index > 0) {
            String before = around.get(index - 1).id();
            row.add(HubButton.of("previous", Text.key("controlcore.guide.previous", "Previous")));
            actions.put("previous", click -> move(before));
        }
        if (index >= 0 && index < around.size() - 1) {
            String after = around.get(index + 1).id();
            row.add(HubButton.of("next", Text.key("controlcore.guide.next", "Next")));
            actions.put("next", click -> move(after));
        }
        if (opens) {
            boolean marked = guide.bookmarks(player).contains(entry.id());
            row.add(
                    marked
                            ? HubButton.of("unbookmark", Text.key("controlcore.guide.unbookmark", "Remove bookmark"))
                            : HubButton.of("bookmark", Text.key("controlcore.guide.bookmark", "Bookmark")));
            actions.put("bookmark", click -> told(guide.bookmark(player, entry.id())));
            actions.put("unbookmark", click -> told(guide.unbookmark(player, entry.id())));
        }
        if (!row.isEmpty()) {
            elements.add(HubElement.Buttons.of("entry-buttons", row.toArray(HubButton[]::new)));
        }
    }

    private void parts(GuideEntry entry, List<HubElement> elements) {
        boolean left = false;
        int number = 0;
        for (GuidePart part : entry.parts()) {
            number++;
            if (part.unlockKey().isPresent()
                    && !guide.holds(player, part.unlockKey().get())) {
                left = true;
                continue;
            }
            String id = "p:" + number;
            elements.add(
                    switch (part.kind()) {
                        case HEADING -> HubElement.Heading.of(id, part.text());
                        case PARAGRAPH -> HubElement.Paragraph.of(id, part.text());
                        case FACT -> HubElement.Fact.of(id, part.text(), part.value());
                    });
        }
        if (left) {
            elements.add(HubElement.Paragraph.of("more", Text.key("controlcore.guide.more", "More to find.")));
        }
    }

    // ---- Bookmarks

    private void bookmarks(List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        elements.add(HubElement.Heading.of("title", Text.key("controlcore.guide.bookmarks_title", "Bookmarks")));
        List<String> marked = guide.bookmarks(player);
        if (marked.isEmpty()) {
            elements.add(HubElement.Paragraph.of(
                    "none",
                    Text.key(
                            "controlcore.guide.no_bookmarks",
                            "You have no bookmarks yet. Open an entry and press Bookmark.")));
            return;
        }
        for (String id : marked) {
            Optional<GuideEntry> found = guide.entry(id);
            if (found.isEmpty()) {
                continue;
            }
            GuideEntry entry = found.get();
            String key = opaque(entry.id());
            boolean opens = guide.opens(player, entry);
            Card card = Card.of(
                    "b:" + key,
                    opens ? entry.title() : locked(),
                    chapterHolding(entry.id()).map(GuideChapter::title).orElse(Text.of("")));
            elements.add(
                    CardGrid.of("bookmark-grid:" + key, List.of(card.withButton(HubButton.of("o:" + key, open())))));
            elements.add(HubElement.Buttons.of(
                    "bookmark-row:" + key, HubButton.of("r:" + key, Text.key("controlcore.guide.remove", "Remove"))));
            actions.put("o:" + key, click -> enter(entry.id()));
            actions.put("r:" + key, click -> told(guide.unbookmark(player, entry.id())));
        }
    }

    // ---- Search

    private void searchField(
            List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions, String value) {
        elements.add(new HubElement.Field(
                "search",
                Text.key("controlcore.guide.search", "Search the Guide"),
                value,
                SEARCH_LENGTH,
                Optional.of(Text.key("controlcore.hub.search_button", "Search"))));
        actions.put("search", click -> startSearch(click.value().orElse("").strip()));
    }

    private void search(Search at, List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        searchField(elements, actions, at.query());
        switch (at.status()) {
            case WAITING ->
                elements.add(
                        HubElement.Paragraph.of("waiting", Text.key("controlcore.guide.searching", "Searching...")));
            case FAILED ->
                elements.add(HubElement.Empty.of(
                        "failed",
                        Text.key("controlcore.errors.guide.search_failed", "The Guide search is not available now.")));
            case DONE -> {
                if (at.hits().isEmpty()) {
                    elements.add(HubElement.Empty.of(
                            "none",
                            Text.key("controlcore.guide.nothing_found", "Nothing found for \"{query}\".")
                                    .with("query", at.query())));
                    return;
                }
                List<Card> cards = new ArrayList<>();
                for (GuideHit hit : at.hits()) {
                    String id = "h:" + opaque(hit.entryId());
                    cards.add(Card.of(id, Text.of(hit.title()), Text.of(hit.chapterTitle()))
                            .withButton(HubButton.of(id, open())));
                    actions.put(id, click -> enter(hit.entryId()));
                }
                elements.add(CardGrid.of("hits", cards));
            }
        }
    }

    /** Asks for the search and shows it when it is ready. The answer may come from any thread. */
    private HubReply startSearch(String query) {
        CompletableFuture<Result<List<GuideHit>>> asked = guide.search(player, query);
        boolean refused = asked.isDone()
                && !asked.isCompletedExceptionally()
                && asked.join().isFailure();
        if (refused) {
            return HubReply.refused(Text.of(tr.error(asked.join().error())));
        }
        long mine;
        synchronized (this) {
            mine = ++moves;
            Search now = new Search(query, List.of(), Status.WAITING);
            if (stack.getLast() instanceof Search) {
                stack.set(stack.size() - 1, now);
            } else {
                stack.add(now);
            }
        }
        if (asked.isDone()) {
            answered(mine, query, asked.isCompletedExceptionally() ? null : asked.join());
        } else {
            asked.whenComplete((result, failure) -> {
                if (answered(mine, query, failure == null ? result : null)) {
                    redraw.accept(player);
                }
            });
        }
        return HubReply.none();
    }

    /** Takes the answer only if the player is still looking at the search that asked for it. */
    private synchronized boolean answered(long mine, String query, Result<List<GuideHit>> result) {
        if (mine != moves || !(stack.getLast() instanceof Search)) {
            return false;
        }
        boolean worked = result != null && result.isSuccess();
        stack.set(
                stack.size() - 1,
                new Search(query, worked ? result.value() : List.of(), worked ? Status.DONE : Status.FAILED));
        return true;
    }

    // ---- Moves

    // A click runs after read() let go of the lock, and a search answer comes from another thread, so every change of
    // where the player is takes the lock; the service calls around it do not.
    private synchronized HubReply push(Frame frame) {
        stack.add(frame);
        moves++;
        return HubReply.none();
    }

    private synchronized HubReply turn(Chapter at, int page) {
        stack.set(stack.size() - 1, new Chapter(at.id(), page));
        moves++;
        return HubReply.none();
    }

    /** Opens an entry. One that is locked is shown as locked and not remembered as read. */
    private HubReply enter(String entryId) {
        Optional<GuideEntry> found = guide.entry(entryId);
        found.filter(entry -> guide.opens(player, entry)).ifPresent(entry -> guide.remember(player, entry.id()));
        return push(new Entry(found.map(GuideEntry::id).orElse(entryId)));
    }

    /** Previous and Next stay at the same depth, so Back leaves the entries. */
    private HubReply move(String entryId) {
        guide.entry(entryId)
                .filter(entry -> guide.opens(player, entry))
                .ifPresent(entry -> guide.remember(player, entry.id()));
        synchronized (this) {
            stack.set(stack.size() - 1, new Entry(entryId));
            moves++;
        }
        return HubReply.none();
    }

    private HubReply told(Result<Void> done) {
        return done.fold(nothing -> HubReply.none(), error -> HubReply.refused(Text.of(tr.error(error))));
    }

    // ---- Helpers

    private void gone(List<HubElement> elements) {
        elements.add(HubElement.Empty.of("gone", Text.key("controlcore.guide.gone", "This page is no longer here.")));
    }

    private Optional<GuideChapter> chapterOf(String id) {
        return guide.chapters().stream()
                .filter(chapter -> chapter.id().equals(id))
                .findFirst();
    }

    private Optional<GuideChapter> chapterHolding(String entryId) {
        return guide.chapters().stream()
                .filter(chapter ->
                        chapter.entries().stream().anyMatch(entry -> entry.id().equals(entryId)))
                .findFirst();
    }

    private static int indexOf(List<GuideEntry> entries, String id) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private static Text locked() {
        return Text.key("controlcore.guide.locked", "???");
    }

    private static Text open() {
        return Text.key("controlcore.guide.open", "Open");
    }

    /** A stand-in for an id, the same each time, that says nothing about the mod. */
    static String opaque(String id) {
        return UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8))
                .toString()
                .replace("-", "")
                .substring(0, 12);
    }
}
