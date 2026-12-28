package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.GuideApi;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuidePart;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.HubView.View;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The Guide as a player sees it: the tab, the pages, Back, bookmarks, search and the commands. */
class GuideReaderRuntimeTest extends RuntimeTestBase {

    static final String MOONS = "acme:moons";
    static final String STARS = "acme:stars";
    static final String PAGE = "controlcore:guide";

    GuideApi guide;
    PlayerInfo ana;
    PlayerInfo ben;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        platform.players.join("Admin");
        ana = platform.players.join("Ana");
        ben = platform.players.join("Ben");
        guide = ControlCoreApi.get().guide();
    }

    static GuidePart say(String text) {
        return GuidePart.paragraph(Text.of(text));
    }

    GuideEntry full() {
        return GuideEntry.of(
                "acme:full",
                Text.of("Full moon"),
                List.of(
                        GuidePart.heading(Text.of("Phases")),
                        say("It is round and bright."),
                        GuidePart.fact(Text.of("Seen"), Text.of("monthly")).lockedBy("acme:wolf"),
                        say("Wolves howl.").lockedBy("acme:wolf")));
    }

    GuideEntry blood() {
        return GuideEntry.of("acme:blood", Text.of("Blood moon"), List.of(say("It turns the sky red.")))
                .lockedBy("acme:blood")
                .withHint(Text.of("Look up on a red night."));
    }

    GuideEntry wolf() {
        return GuideEntry.of("acme:wolfpack", Text.of("Wolf pack"), List.of(say("They hunt together.")))
                .lockedBy("acme:wolf");
    }

    void content() {
        register(MOONS, "Night sky", full(), blood(), wolf());
    }

    void register(String chapter, String title, GuideEntry... entries) {
        assertThat(guide.register(
                                chapter.substring(0, chapter.indexOf(':')),
                                GuideChapter.of(chapter, Text.of(title), List.of(entries)))
                        .isSuccess())
                .isTrue();
    }

    List<ControlPanelTab> tabs(PlayerInfo player) {
        platform.commands.run("cc-hub", player, Map.of());
        return HubMenu.tabs(platform.controlPanel.lastRequest, platform.controlPanel.lastContent);
    }

    HubView open(PlayerInfo player) {
        assertThat(platform.commands.run("cc-guide", player, Map.of()).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    static View click(HubView hub, String elementId, String value) {
        View now = hub.current();
        return hub.click(now.pageId(), now.cardId(), elementId, Optional.ofNullable(value))
                .orElseThrow();
    }

    static List<HubElement> all(View view) {
        List<HubElement> out = new ArrayList<>();
        for (HubElement element : view.elements()) {
            out.add(element);
            if (element instanceof HubElement.CardGrid grid) {
                out.addAll(grid.cards());
            }
        }
        return out;
    }

    static List<HubButton> buttons(View view) {
        List<HubButton> out = new ArrayList<>();
        for (HubElement element : all(view)) {
            if (element instanceof HubElement.Buttons row) {
                out.addAll(row.buttons());
            } else if (element instanceof HubElement.Card card) {
                card.button().ifPresent(out::add);
            } else if (element instanceof HubElement.Empty empty) {
                empty.button().ifPresent(out::add);
            }
        }
        return out;
    }

    static List<String> labels(View view) {
        return buttons(view).stream()
                .map(button -> button.label().fallbackText())
                .toList();
    }

    static View press(HubView hub, String label) {
        HubButton button = buttons(hub.current()).stream()
                .filter(candidate -> candidate.label().fallbackText().equals(label))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no button " + label + " in " + labels(hub.current())));
        return click(hub, button.id(), null);
    }

    /** The button of the card with this title. */
    static View open(HubView hub, String title) {
        HubElement.Card card = all(hub.current()).stream()
                .filter(HubElement.Card.class::isInstance)
                .map(HubElement.Card.class::cast)
                .filter(candidate -> candidate.title().fallbackText().equals(title))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no card " + title + " in " + titles(hub.current())));
        return click(hub, card.button().orElseThrow().id(), null);
    }

    static List<String> titles(View view) {
        return all(view).stream()
                .filter(HubElement.Card.class::isInstance)
                .map(element -> ((HubElement.Card) element).title().fallbackText())
                .toList();
    }

    /** Every word a player could read on the page, and every element id sent to the client. */
    static List<String> words(View view) {
        List<String> out = new ArrayList<>();
        out.add(view.notice());
        out.add(view.title().fallbackText());
        for (HubElement element : all(view)) {
            out.add(element.id());
            switch (element) {
                case HubElement.Heading heading -> out.add(heading.text().fallbackText());
                case HubElement.Paragraph paragraph -> out.add(paragraph.text().fallbackText());
                case HubElement.Fact fact -> {
                    out.add(fact.label().fallbackText());
                    out.add(fact.value().fallbackText());
                }
                case HubElement.Card card -> {
                    out.add(card.title().fallbackText());
                    out.add(card.corner().fallbackText());
                    out.add(card.body().fallbackText());
                    out.add(card.state().fallbackText());
                }
                case HubElement.Empty empty -> out.add(empty.text().fallbackText());
                case HubElement.Field field -> {
                    out.add(field.label().fallbackText());
                    out.add(field.value());
                }
                default -> {}
            }
        }
        buttons(view).forEach(button -> {
            out.add(button.id());
            out.add(button.label().fallbackText());
        });
        return out;
    }

    static List<String> paragraphs(View view) {
        return all(view).stream()
                .filter(HubElement.Paragraph.class::isInstance)
                .map(element -> ((HubElement.Paragraph) element).text().fallbackText())
                .toList();
    }

    static List<String> headings(View view) {
        return all(view).stream()
                .filter(HubElement.Heading.class::isInstance)
                .map(element -> ((HubElement.Heading) element).text().fallbackText())
                .toList();
    }

    static String corner(View view, String title) {
        return all(view).stream()
                .filter(HubElement.Card.class::isInstance)
                .map(HubElement.Card.class::cast)
                .filter(card -> card.title().fallbackText().equals(title))
                .findFirst()
                .orElseThrow()
                .corner()
                .fallbackText();
    }

    @Test
    void theGuideSearchBoxSaysSearchNotSave() {
        content();
        assertThat(open(ana).current().elements())
                .filteredOn(e -> e.id().equals("search"))
                .singleElement()
                .satisfies(e -> assertThat(((HubElement.Field) e).submitLabel().map(Text::fallback))
                        .contains("Search"));
    }

    @Test
    void withNoChaptersThereIsNoTabAndTheCommandSaysSo() {
        assertThat(tabs(ana)).doesNotContain(ControlPanelTab.GUIDE);
        var refused = platform.commands.run("cc-guide", ana, Map.of());
        assertThat(refused.isFailure()).isTrue();
        assertThat(refused.error().message().fallbackText()).isEqualTo("No mod has added a guide yet.");

        content();
        assertThat(tabs(ana)).contains(ControlPanelTab.GUIDE);
        assertThat(guide.unregister("acme", MOONS).isSuccess()).isTrue();
        assertThat(tabs(ana)).doesNotContain(ControlPanelTab.GUIDE);
    }

    @Test
    void theGuideCanBeTheStartTabAndFallsBackToHomeWithNoChapters() {
        assertThat(platform.commands
                        .run("cc-pref", ana, Map.of("id", "controlcore:panel-start-tab", "value", "Guide"))
                        .isSuccess())
                .isTrue();
        platform.commands.run("cc-hub", ana, Map.of());
        assertThat(platform.controlPanel.lastTab).isEqualTo(ControlPanelTab.HOME);

        content();
        platform.commands.run("cc-hub", ana, Map.of());
        assertThat(platform.controlPanel.lastTab).isEqualTo(ControlPanelTab.GUIDE);
    }

    @Test
    void aChapterCardCountsWhatThePlayerCanOpenNotWhatTheyRead() {
        content();
        HubView hub = open(ana);
        assertThat(hub.pageId()).isEqualTo(PAGE);
        assertThat(corner(hub.current(), "Night sky")).isEqualTo("1 / 3");
        HubElement.CardGrid grid = (HubElement.CardGrid) all(hub.current()).stream()
                .filter(HubElement.CardGrid.class::isInstance)
                .findFirst()
                .orElseThrow();
        assertThat(grid.total())
                .as("the grid's own total counts the cards drawn")
                .isEmpty();

        assertThat(guide.unlock(ana.id(), "acme:blood").isSuccess()).isTrue();
        assertThat(corner(hub.current(), "Night sky")).isEqualTo("2 / 3");

        open(hub, "Night sky");
        open(hub, "Full moon");
        hub.back();
        open(hub, "Blood moon");
        hub.back();
        hub.back();
        assertThat(corner(hub.current(), "Night sky"))
                .as("opening changes nothing")
                .isEqualTo("2 / 3");
        assertThat(guide.unlock(ana.id(), "acme:wolf").isSuccess()).isTrue();
        assertThat(all(hub.current()).stream()
                        .filter(HubElement.Card.class::isInstance)
                        .map(element -> ((HubElement.Card) element).corner().fallbackText()))
                .containsExactly("");
    }

    @Test
    void aLockedEntryShowsQuestionMarksAndItsHintAndOpensToTheHintOnly() {
        content();
        HubView hub = open(ana);
        open(hub, "Night sky");
        assertThat(titles(hub.current())).containsExactly("Full moon", "???", "???");

        View locked = open(hub, "???");
        assertThat(locked.pageId()).isEqualTo(PAGE);
        assertThat(words(locked)).contains("???", "Look up on a red night.").doesNotContain("Blood moon");
        assertThat(paragraphs(locked)).doesNotContain("It turns the sky red.");
        assertThat(labels(locked)).doesNotContain("Bookmark");

        assertThat(guide.unlock(ana.id(), "acme:blood").isSuccess()).isTrue();
        View now = hub.current();
        assertThat(paragraphs(now)).contains("It turns the sky red.");
        assertThat(headings(now)).contains("Blood moon");
    }

    @Test
    void aLockedPartIsLeftOutWithOneLineAtTheEnd() {
        content();
        HubView hub = open(ana);
        open(hub, "Night sky");
        View entry = open(hub, "Full moon");
        assertThat(paragraphs(entry)).containsExactly("It is round and bright.", "More to find.");
        assertThat(words(entry)).doesNotContain("Wolves howl.", "monthly");

        assertThat(guide.unlock(ana.id(), "acme:wolf").isSuccess()).isTrue();
        assertThat(paragraphs(hub.current())).containsExactly("It is round and bright.", "Wolves howl.");
        assertThat(words(hub.current())).contains("monthly");
    }

    @Test
    void backAndPreviousAndNextGoThroughThePageState() {
        content();
        HubView hub = open(ana);
        assertThat(hub.current().canGoBack()).isFalse();
        View chapter = open(hub, "Night sky");
        assertThat(chapter.canGoBack()).isTrue();
        View entry = open(hub, "Full moon");
        assertThat(labels(entry)).contains("Next").doesNotContain("Previous");

        View next = press(hub, "Next");
        assertThat(headings(next)).contains("???");
        assertThat(labels(next)).contains("Previous", "Next");
        View last = press(hub, "Next");
        assertThat(labels(last)).contains("Previous").doesNotContain("Next");
        press(hub, "Previous");

        View back = hub.back();
        assertThat(titles(back))
                .as("Back leaves the entries, not the last entry")
                .containsExactly("Full moon", "???", "???");
        View home = hub.back();
        assertThat(titles(home)).contains("Night sky");
        assertThat(home.canGoBack()).isFalse();
    }

    @Test
    void aChapterPagesAtFortyEntries() {
        GuideEntry[] entries = IntStream.range(0, 45)
                .mapToObj(i -> GuideEntry.of("acme:e" + i, Text.of("E" + String.format("%02d", i)), List.of()))
                .toArray(GuideEntry[]::new);
        register(MOONS, "Many", entries);
        HubView hub = open(ana);
        View first = open(hub, "Many");
        assertThat(titles(first)).hasSize(40).startsWith("E00").endsWith("E39");
        assertThat(labels(first)).contains("Next page").doesNotContain("Previous page");

        View second = press(hub, "Next page");
        assertThat(titles(second)).containsExactly("E40", "E41", "E42", "E43", "E44");
        assertThat(labels(second)).contains("Previous page").doesNotContain("Next page");
        assertThat(titles(press(hub, "Previous page"))).hasSize(40);
        assertThat(titles(hub.back()))
                .as("Back leaves the chapter, not the page")
                .contains("Many");
    }

    @Test
    void entriesAreListedUnderTheirGroupHeading() {
        register(
                MOONS,
                "Night sky",
                GuideEntry.of("acme:a", Text.of("A"), List.of()).inGroup(Text.of("Bright")),
                GuideEntry.of("acme:b", Text.of("B"), List.of()).inGroup(Text.of("Bright")),
                GuideEntry.of("acme:c", Text.of("C"), List.of()).inGroup(Text.of("Dim")));
        HubView hub = open(ana);
        View chapter = open(hub, "Night sky");
        assertThat(headings(chapter)).contains("Bright", "Dim");
    }

    @Test
    void bookmarksAreAddedListedAndRemovedOnScreen() {
        content();
        HubView hub = open(ana);
        open(hub, "Night sky");
        open(hub, "Full moon");
        press(hub, "Bookmark");
        assertThat(guide.bookmarks(ana.id())).containsExactly("acme:full");
        assertThat(labels(hub.current())).contains("Remove bookmark").doesNotContain("Bookmark");

        hub.back();
        View home = hub.back();
        assertThat(labels(home)).contains("Bookmarks (1)");
        View list = press(hub, "Bookmarks (1)");
        assertThat(words(list)).contains("Full moon");
        press(hub, "Remove");
        assertThat(guide.bookmarks(ana.id())).isEmpty();
        assertThat(paragraphs(hub.current())).contains("You have no bookmarks yet. Open an entry and press Bookmark.");
    }

    @Test
    void aBookmarkOfAnEntryThatIsLockedAgainIsShownAsQuestionMarks() {
        content();
        guide.unlock(ana.id(), "acme:blood");
        assertThat(guide.bookmark(ana.id(), "acme:blood").isSuccess()).isTrue();
        guide.lock(ana.id(), "acme:blood");

        HubView hub = open(ana);
        View list = press(hub, "Bookmarks (1)");
        assertThat(words(list)).contains("???").doesNotContain("Blood moon");
        View entry = press(hub, "Open");
        assertThat(headings(entry)).contains("???");
        assertThat(words(entry)).doesNotContain("Blood moon");
        hub.back();
        press(hub, "Remove");
        assertThat(guide.bookmarks(ana.id())).isEmpty();
    }

    /** Waits for the answer of a search that is built away from this thread. */
    static View settled(HubView hub) throws InterruptedException {
        for (int i = 0; i < 200 && paragraphs(hub.current()).contains("Searching..."); i++) {
            Thread.sleep(25);
        }
        return hub.current();
    }

    @Test
    void searchRunsFromTheFieldAndNeverFindsALockedEntry() throws Exception {
        content();
        HubView hub = open(ana);
        HubElement.Field field = (HubElement.Field) all(hub.current()).stream()
                .filter(HubElement.Field.class::isInstance)
                .findFirst()
                .orElseThrow();
        assertThat(field.maxLength()).isEqualTo(40);

        View tooShort = click(hub, field.id(), "m");
        assertThat(tooShort.notice()).isEqualTo("Type at least 2 letters to search.");
        assertThat(tooShort.pageId()).isEqualTo(PAGE);

        click(hub, field.id(), "MOON");
        View found = settled(hub);
        assertThat(titles(found)).containsExactly("Full moon");
        click(hub, field.id(), "blood");
        View nothing = settled(hub);
        assertThat(titles(nothing)).isEmpty();
        assertThat(words(nothing)).contains("Nothing found for \"blood\".");

        guide.unlock(ana.id(), "acme:blood");
        click(hub, field.id(), "blood");
        View now = settled(hub);
        assertThat(titles(now)).containsExactly("Blood moon");
        View entry = open(hub, "Blood moon");
        assertThat(headings(entry)).contains("Blood moon");
        assertThat(titles(hub.back())).containsExactly("Blood moon");
        assertThat(titles(hub.back())).contains("Night sky");
    }

    @Test
    void aSearchAnsweredLaterIsShownWhenTheTextIsReadyAndAnOldAnswerIsIgnored() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        platform.onTranslationLookup = key -> {
            if (key.endsWith(GuideSearchRuntimeTest.KEY)) {
                inside.countDown();
                try {
                    go.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        register(
                MOONS,
                "Night sky",
                new GuideEntry(
                        "acme:full",
                        GuideSearchRuntimeTest.KEYED,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        List.of()));
        HubView hub = open(ana);
        int refreshes = platform.controlPanel.refreshed.size();

        View waiting = click(hub, "search", "guide");
        assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(paragraphs(waiting)).contains("Searching...");
        go.countDown();
        for (int i = 0; i < 100 && platform.controlPanel.refreshed.size() == refreshes; i++) {
            Thread.sleep(50);
        }
        assertThat(platform.controlPanel.refreshed)
                .as("the page is asked to draw again")
                .hasSize(refreshes + 1);
        assertThat(titles(hub.current())).containsExactly("That entry is not in the Guide.");

        // A second search that the player leaves before it is answered.
        CountDownLatch inside2 = new CountDownLatch(1);
        CountDownLatch go2 = new CountDownLatch(1);
        platform.onTranslationLookup = key -> {};
        guide.unregister("acme", MOONS);
        platform.onTranslationLookup = key -> {
            if (key.endsWith(GuideSearchRuntimeTest.KEY)) {
                inside2.countDown();
                try {
                    go2.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        register(
                MOONS,
                "Night sky",
                new GuideEntry(
                        "acme:full",
                        GuideSearchRuntimeTest.KEYED,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        List.of()));
        hub.back();
        int before = platform.controlPanel.refreshed.size();
        click(hub, "search", "guide");
        assertThat(inside2.await(10, TimeUnit.SECONDS)).isTrue();
        View home = hub.back();
        assertThat(home.canGoBack()).isFalse();
        go2.countDown();
        CompletableFuture<?> ready = guide.search(ana.id(), "guide");
        ready.get(10, TimeUnit.SECONDS);
        Thread.sleep(300);
        assertThat(platform.controlPanel.refreshed)
                .as("a stale answer asks for nothing")
                .hasSize(before);
        assertThat(titles(hub.current())).as("and shows nothing").containsExactly("Night sky");
    }

    @Test
    void aPageForAnEntryThatIsGoneOrLockedAgainSaysSo() {
        content();
        register(STARS, "Stars", GuideEntry.of("acme:vega", Text.of("Vega"), List.of()));
        guide.unlock(ana.id(), "acme:blood");
        HubView hub = open(ana);
        open(hub, "Night sky");
        open(hub, "Blood moon");
        guide.lock(ana.id(), "acme:blood");
        View locked = hub.current();
        assertThat(words(locked))
                .as("locked again is shown as locked, not as gone")
                .contains("???")
                .doesNotContain("Blood moon", "It turns the sky red.", "This page is no longer here.");
        assertThat(locked.canGoBack()).isTrue();

        guide.unlock(ana.id(), "acme:blood");
        hub.back();
        open(hub, "Full moon");
        assertThat(guide.unregister("acme", MOONS).isSuccess()).isTrue();
        View gone = hub.current();
        assertThat(words(gone)).contains("This page is no longer here.");
        View chapter = hub.back();
        assertThat(words(chapter)).as("the chapter is gone too").contains("This page is no longer here.");
        assertThat(titles(hub.back())).contains("Stars");
    }

    @Test
    void aPageShowsTheNewContentWhenTheEntryWasRegisteredAgain() {
        content();
        HubView hub = open(ana);
        open(hub, "Night sky");
        open(hub, "Full moon");
        register(
                MOONS,
                "Night sky",
                GuideEntry.of("acme:full", Text.of("Full moon"), List.of(say("New text."))),
                blood(),
                wolf());
        assertThat(paragraphs(hub.current())).containsExactly("New text.");
    }

    @Test
    void neverAModsNameOrRawIdIsShownToAnyone() throws Exception {
        content();
        guide.unlock(ana.id(), "acme:blood");
        guide.bookmark(ana.id(), "acme:blood");
        List<String> seen = new ArrayList<>();
        for (PlayerInfo player : List.of(ana, ben)) {
            HubView hub = open(player);
            seen.addAll(words(hub.current()));
            seen.addAll(words(open(hub, "Night sky")));
            seen.addAll(words(open(hub, "Full moon")));
            seen.addAll(words(press(hub, "Next")));
            hub.back();
            hub.back();
            click(hub, "search", "moon");
            seen.addAll(words(settled(hub)));
            hub.back();
            seen.addAll(words(
                    press(hub, "Bookmarks (" + guide.bookmarks(player.id()).size() + ")")));
        }
        assertThat(seen).isNotEmpty();
        assertThat(String.join("\n", seen).toLowerCase()).doesNotContain("acme").doesNotContain("moons");
    }

    @Test
    void theCommandsDoWhatTheirScreensDo() throws Exception {
        content();
        guide.unlock(ana.id(), "acme:blood");

        var found = platform.commands.run("cc-guide-search", ana, Map.of("words", "moon"));
        assertThat(found.isSuccess()).isTrue();
        String text = found.value().later().orElseThrow().toCompletableFuture().get(10, TimeUnit.SECONDS);
        assertThat(text).contains("Full moon", "Blood moon", "Night sky").doesNotContain("acme");
        String locked = platform.commands
                .run("cc-guide-search", ben, Map.of("words", "blood"))
                .value()
                .later()
                .orElseThrow()
                .toCompletableFuture()
                .get(10, TimeUnit.SECONDS);
        assertThat(locked).doesNotContain("Blood moon");
        var tooShort = platform.commands.run("cc-guide-search", ana, Map.of("words", "m"));
        assertThat(
                        tooShort.isSuccess()
                                ? tooShort.value()
                                        .later()
                                        .orElseThrow()
                                        .toCompletableFuture()
                                        .get(10, TimeUnit.SECONDS)
                                : tooShort.error().message().fallbackText())
                .isEqualTo("Type at least 2 letters to search.");

        assertThat(platform.commands
                        .run("cc-guide-bookmark", ana, Map.of("entry", "Blood moon"))
                        .isSuccess())
                .isTrue();
        assertThat(guide.bookmarks(ana.id())).containsExactly("acme:blood");
        var list = platform.commands.run("cc-guide-bookmarks", ana, Map.of());
        assertThat(list.value().text().orElse("")).contains("Blood moon");
        assertThat(platform.commands
                        .run("cc-guide-bookmark", ana, Map.of("entry", "acme:blood"))
                        .isSuccess())
                .isTrue();
        assertThat(guide.bookmarks(ana.id())).isEmpty();
        assertThat(platform.commands
                        .run("cc-guide-bookmarks", ana, Map.of())
                        .value()
                        .text()
                        .orElse(""))
                .contains("no bookmarks");

        var lockedMark = platform.commands.run("cc-guide-bookmark", ben, Map.of("entry", "Blood moon"));
        var unknownMark = platform.commands.run("cc-guide-bookmark", ben, Map.of("entry", "No such entry"));
        assertThat(lockedMark.isFailure())
                .as("a title that is locked is not found")
                .isTrue();
        assertThat(lockedMark.error().code())
                .as("and it is refused like a title that does not exist, so it does not tell that one is there")
                .isEqualTo(unknownMark.error().code());
        assertThat(lockedMark.error().message().fallbackText())
                .isEqualTo(unknownMark.error().message().fallbackText());
        assertThat(platform.commands
                        .run("cc-guide-bookmark", ben, Map.of("entry", "acme:blood"))
                        .isFailure())
                .isTrue();
        assertThat(guide.bookmarks(ben.id())).isEmpty();
    }

    /** The page object of a session, and how many moves it counted. A move is any change of where the player is. */
    static Object pageOf(HubView hub) throws Exception {
        var field = hub.getClass().getDeclaredField("guide");
        field.setAccessible(true);
        return field.get(hub);
    }

    static long movesOf(Object page) throws Exception {
        var field = page.getClass().getDeclaredField("moves");
        field.setAccessible(true);
        return field.getLong(page);
    }

    static String idOfButton(View view, String label) {
        return buttons(view).stream()
                .filter(button -> button.label().fallbackText().equals(label))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no button " + label + " in " + labels(view)))
                .id();
    }

    static String idOfCard(View view, String title) {
        return all(view).stream()
                .filter(HubElement.Card.class::isInstance)
                .map(HubElement.Card.class::cast)
                .filter(card -> card.title().fallbackText().equals(title))
                .findFirst()
                .orElseThrow()
                .button()
                .orElseThrow()
                .id();
    }

    /**
     * Presses a button while another thread is inside the page's lock, as a late search answer is while it decides.
     * Returns how many moves the page counted before that thread let go.
     */
    long movesWhileTheLockIsHeld(HubView hub, String elementId) throws Exception {
        return movesWhileTheLockIsHeld(hub, elementId, Optional.empty());
    }

    @SuppressWarnings("unchecked")
    long movesWhileTheLockIsHeld(HubView hub, String elementId, Optional<String> value) throws Exception {
        Object page = pageOf(hub);
        // The action is taken from what the page drew and run after the page let go, as a click is.
        var read = page.getClass().getDeclaredMethod("read");
        read.setAccessible(true);
        Object shown = read.invoke(page);
        var onClick = shown.getClass().getDeclaredMethod("onClick");
        onClick.setAccessible(true);
        var action = (java.util.function.Function<HubClick, HubReply>) onClick.invoke(shown);
        CountDownLatch holding = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread holder = new Thread(() -> {
            synchronized (page) {
                holding.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        holder.start();
        assertThat(holding.await(10, TimeUnit.SECONDS)).isTrue();
        long before = movesOf(page);
        CompletableFuture<HubReply> clicked =
                CompletableFuture.supplyAsync(() -> action.apply(new HubClick(ana.id(), PAGE, elementId, value)));
        Thread.sleep(300);
        long during = movesOf(page);
        release.countDown();
        clicked.get(10, TimeUnit.SECONDS);
        holder.join(10_000);
        assertThat(before).isLessThanOrEqualTo(during);
        return during - before;
    }

    @Test
    void aClickThatMovesThePlayerWaitsForThePageLockSoALateSearchAnswerCannotOverwriteIt() throws Exception {
        GuideEntry[] many = IntStream.range(0, 45)
                .mapToObj(i -> GuideEntry.of("acme:e" + i, Text.of("E" + String.format("%02d", i)), List.of()))
                .toArray(GuideEntry[]::new);
        register(STARS, "Many", many);
        content();
        HubView hub = open(ana);

        assertThat(movesWhileTheLockIsHeld(hub, idOfCard(hub.current(), "Night sky")))
                .as("opening a chapter")
                .isZero();
        assertThat(hub.current().canGoBack()).isTrue();
        hub.back();

        open(hub, "Many");
        assertThat(movesWhileTheLockIsHeld(hub, idOfButton(hub.current(), "Next page")))
                .as("turning a page of a chapter")
                .isZero();
        hub.back();

        open(hub, "Night sky");
        open(hub, "Full moon");
        assertThat(movesWhileTheLockIsHeld(hub, idOfButton(hub.current(), "Next")))
                .as("Previous and Next")
                .isZero();
        hub.back();
        assertThat(movesWhileTheLockIsHeld(hub, idOfCard(hub.current(), "Full moon")))
                .as("opening an entry")
                .isZero();
        hub.back();
        hub.back();
        assertThat(movesWhileTheLockIsHeld(hub, "search", Optional.of("moon")))
                .as("starting a search")
                .isZero();
    }

    /** The last place the page is at, as its own text. */
    static String whereThePlayerIs(Object page) throws Exception {
        var field = page.getClass().getDeclaredField("stack");
        field.setAccessible(true);
        var stack = (List<?>) field.get(page);
        return stack.get(stack.size() - 1).toString();
    }

    @Test
    void aSearchAnswerThatComesWhileThePageLockIsHeldWaitsForIt() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        platform.onTranslationLookup = key -> {
            if (key.endsWith(GuideSearchRuntimeTest.KEY)) {
                inside.countDown();
                try {
                    go.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        register(
                MOONS,
                "Night sky",
                new GuideEntry(
                        "acme:full",
                        GuideSearchRuntimeTest.KEYED,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        List.of()));
        HubView hub = open(ana);
        Object page = pageOf(hub);
        click(hub, "search", "guide");
        assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(whereThePlayerIs(page)).contains("WAITING");

        CountDownLatch holding = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread holder = new Thread(() -> {
            synchronized (page) {
                holding.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        holder.start();
        assertThat(holding.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();
        Thread.sleep(400);
        String whileHeld = whereThePlayerIs(page);
        release.countDown();
        holder.join(10_000);
        for (int i = 0; i < 100 && whereThePlayerIs(page).contains("WAITING"); i++) {
            Thread.sleep(25);
        }

        assertThat(whileHeld)
                .as("the answer did not change the page while another thread was in it")
                .contains("WAITING");
        assertThat(whereThePlayerIs(page))
                .as("and it does once the page lets go")
                .contains("DONE");
    }

    @Test
    void theBookmarksCommandShowsAnEntryThatIsLockedAgainAsQuestionMarks() {
        content();
        guide.unlock(ana.id(), "acme:blood");
        guide.bookmark(ana.id(), "acme:blood");
        guide.lock(ana.id(), "acme:blood");

        String text = platform.commands
                .run("cc-guide-bookmarks", ana, Map.of())
                .value()
                .text()
                .orElse("");

        assertThat(text).contains("???").doesNotContain("Blood moon");
    }

    @Test
    void thePanelRefusesToOpenTheGuideWithNoChaptersInTheWordsOfTheCommands() {
        var panel = service(net.ofatech.controlcore.application.controlpanel.ControlPanelService.class);

        var refused = panel.openGuide(ana.id(), Optional.empty());

        assertThat(refused.isFailure()).isTrue();
        assertThat(refused.error().code()).isEqualTo("Guide.Empty");
        assertThat(refused.error().message().fallbackText()).isEqualTo("No mod has added a guide yet.");
    }

    @Test
    void theCommandsAreRefusedWithNoChaptersLikeTheScreen() {
        for (String command : List.of("cc-guide", "cc-guide-bookmarks")) {
            var refused = platform.commands.run(command, ana, Map.of());
            assertThat(refused.isFailure()).as(command).isTrue();
            assertThat(refused.error().message().fallbackText()).isEqualTo("No mod has added a guide yet.");
        }
        var search = platform.commands.run("cc-guide-search", ana, Map.of("words", "moon"));
        assertThat(search.isFailure()).isTrue();
        assertThat(platform.commands
                        .run("cc-guide-bookmark", ana, Map.of("entry", "acme:full"))
                        .isFailure())
                .isTrue();
    }

    @Test
    void openingAnEntryRemembersItAndShowsItOnTheGuidePage() {
        content();
        assertThat(guide.open(ana.id(), "acme:full").isSuccess()).isTrue();
        assertThat(guide.lastRead(ana.id())).contains("acme:full");
        HubView hub = platform.controlPanel.lastContent.hub();
        assertThat(hub.pageId()).isEqualTo(PAGE);
        assertThat(headings(hub.current())).contains("Full moon");
        assertThat(hub.current().canGoBack()).isTrue();
        assertThat(titles(hub.back())).contains("Full moon");
        assertThat(titles(hub.back())).contains("Night sky");

        assertThat(guide.open(ana.id(), "acme:nothing").isFailure()).isTrue();
        assertThat(guide.open(ana.id(), "acme:blood").isSuccess()).isTrue();
        assertThat(guide.lastRead(ana.id()))
                .as("a locked entry is not remembered")
                .contains("acme:full");
        assertThat(words(platform.controlPanel.lastContent.hub().current())).doesNotContain("Blood moon");
    }

    @Test
    void continueReadingOpensTheLastEntryRead() {
        content();
        HubView hub = open(ana);
        assertThat(labels(hub.current())).noneMatch(label -> label.startsWith("Continue reading"));
        open(hub, "Night sky");
        open(hub, "Full moon");
        hub.back();
        View home = hub.back();
        assertThat(labels(home)).contains("Continue reading: Full moon");
        assertThat(headings(press(hub, "Continue reading: Full moon"))).contains("Full moon");
    }

    @Test
    void openIsForOneselfThroughActingFor() {
        content();
        GuideApi asBen = guide.actingFor(ben.id());
        assertThat(asBen.open(ben.id(), "acme:full").isSuccess()).isTrue();
        assertThat(asBen.open(ana.id(), "acme:full").isFailure()).isTrue();
        assertThat(guide.lastRead(ana.id())).isEmpty();
    }
}
