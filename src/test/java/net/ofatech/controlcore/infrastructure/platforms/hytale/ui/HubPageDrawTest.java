package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.protocol.packets.interface_.CustomUICommand;
import com.hypixel.hytale.protocol.packets.interface_.CustomUICommandType;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.runtime.ModRuntime;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.model.hub.Tracked;
import net.ofatech.controlcore.domain.model.hub.Upcoming;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.fakes.FakePlatform;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubPageDrawTest {

    private static final String CLAN = "vampires:clan";
    private static final String SCROLL = "#HubList.ScrollChildIndexIntoView";

    interface Host extends HubPageTab.Host, SettingRowEditor.Host {}

    private final FakePlatform platform = new FakePlatform();
    private final ModRuntime runtime = new ModRuntime(platform, HubPageDrawTest.class.getClassLoader());
    private final List<UICommandBuilder> sent = new ArrayList<>();
    private PlayerInfo ana;
    private UIEventBuilder bound;

    @BeforeEach
    void start() {
        platform.modCatalog.add("Someone:Vampires", false);
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
        Card card = Card.of("coven", Text.of("Coven"), Text.of(""));
        ControlCoreApi.get()
                .hub()
                .pages()
                .register(
                        "vampires",
                        0,
                        HubPage.of(
                                CLAN,
                                Text.of("Clan"),
                                who -> List.of(CardGrid.of("grid", List.of(card))
                                        .withDetails(Map.of(
                                                "coven", List.of(Card.of("inside", Text.of("In"), Text.of(""))))))));
    }

    @AfterEach
    void shutDown() {
        runtime.shutdown();
    }

    @Test
    void anotherPageOrCardStartsAtTheTopAndTheSamePageKeepsItsPlace() {
        HubPageTab tab = tab(CLAN);

        tab.redraw("");
        assertThat(lastSent()).doesNotContainKey(SCROLL);
        tab.handle(click("coven", ""));
        assertThat(lastSent()).containsKey(SCROLL);
        tab.redraw("");
        assertThat(lastSent()).doesNotContainKey(SCROLL);
        tab.openModHub();
        assertThat(lastSent()).containsKey(SCROLL);
    }

    @Test
    void homeDrawsEachBlockIntoItsNamedPlace() {
        post(Duration.ofMinutes(5));
        HubPageTab tab = tab("controlcore:home");
        platform.controlPanel.lastContent.hub().toggleFavourite(SettingId.of("controlcore:panel-start-tab"));

        tab.redraw("");

        String drawn = lastSent().keySet().toString();
        assertThat(drawn)
                .contains(
                        "#HubList[0] #You[0] #",
                        "#HubList[0] #Waiting[0] #",
                        "#HubList[0] #Waiting[1] #",
                        "#HubList[0] #Favourites[1] #");
        // Every row, setting rows too, is added to its place and never to the page's one list.
        assertThat(Arrays.stream(sent.getLast().getCommands())
                        .filter(command -> command.type == CustomUICommandType.Append)
                        .map(command -> command.selector))
                .contains("#HubList", "#HubList[0] #Favourites")
                .filteredOn("#HubList"::equals)
                .hasSize(1);
    }

    @Test
    void aTrackedGoalOnHomeUsesTheNarrowProgressRow() {
        ControlCoreApi.get()
                .hub()
                .tracking()
                .track(
                        ana.id(),
                        Tracked.of("vampires:trunks", Text.of("Trunks"), Text.of("Cut"))
                                .withProgress(14, 20));
        HubPageTab tab = tab("controlcore:home");

        tab.redraw("");

        assertThat(Arrays.stream(sent.getLast().getCommands()).map(command -> command.text == null ? "" : command.text))
                .anyMatch(text -> text.endsWith("HomeProgress.ui"))
                .noneMatch(text -> text.endsWith("HubProgress.ui"));
    }

    @Test
    void newTimesChangeOnlyTheTextOfTheItem() {
        post(Duration.ofMinutes(5));
        HubPageTab tab = tab("controlcore:home");

        tab.showTimesLeft();
        assertThat(sent).isEmpty();

        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(2));
        tab.showTimesLeft();
        assertThat(lastSent()).hasSize(1).allSatisfy((selector, data) -> {
            assertThat(selector).startsWith("#HubList[").endsWith(" #State.Text");
            assertThat(data).contains("3 min left");
        });

        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(3));
        tab.showTimesLeft();
        assertThat(lastSent().values())
                .singleElement()
                .satisfies(data -> assertThat(data).contains("That is no longer available."));
    }

    @Test
    void changingTheReportReasonDoesNotRedrawTheTypedFieldBeforeSubmission() {
        PlayerInfo bob = platform.players.join("Bob");
        platform.deniedNodesFor.put(bob.id(), List.of("admin", "settings"));
        HubPageTab tab = tab("controlcore:people");
        PanelAction player = click(bob.id().toString(), "");
        player.section = "controlcore:people";
        tab.handle(player);
        assertThat(lastSent()).anySatisfy((selector, data) -> {
            assertThat(selector).endsWith(" #Save.Text");
            assertThat(data).contains("Report");
        });
        sent.clear();

        PanelAction reason = click("report-reason:" + bob.id(), bob.id().toString());
        reason.section = player.section;
        reason.value = "griefing";
        tab.handle(reason);
        assertThat(sent).isEmpty();

        PanelAction report = click("report-text:" + bob.id(), bob.id().toString());
        report.section = player.section;
        report.value = "broke the house";
        tab.handle(report);

        assertThat(platform.moderation.data.reports()).singleElement().satisfies(filed -> {
            assertThat(filed.reason()).isEqualTo("griefing");
            assertThat(filed.text()).isEqualTo("broke the house");
        });
    }

    @Test
    void aLookOtherThanSlatePutsAWaitingItemIntoOneBoxAndMarksItWhenAlmostOver() {
        ControlCoreApi.get()
                .hub()
                .waiting()
                .post(
                        ana.id(),
                        WaitingItem.of("vampires:duel", "Someone:Vampires", Text.of("Duel"), Text.of(""))
                                .since(platform.clock.now.minus(Duration.ofSeconds(40)))
                                .until(platform.clock.now.plus(Duration.ofSeconds(20))));
        ControlCoreApi.get()
                .hub()
                .waiting()
                .post(
                        ana.id(),
                        WaitingItem.of("vampires:trade", "Someone:Vampires", Text.of("Trade"), Text.of("Near"))
                                .from(ana)
                                .withAnswer("yes", Text.of("Accept")));
        HubPageTab tab = tab("controlcore:home", new Look("Grimoire"));

        tab.redraw("");

        List<String> appended = Arrays.stream(sent.getLast().getCommands())
                .filter(command -> command.type == CustomUICommandType.Append && command.text != null)
                .map(command -> command.text)
                .toList();
        assertThat(appended).filteredOn(text -> text.endsWith("HomeWaiting.ui")).hasSize(2);
        assertThat(Arrays.stream(sent.getLast().getCommands())
                        .filter(command -> command.type == CustomUICommandType.Append)
                        .filter(command -> "#HubList[0] #Waiting".equals(command.selector))
                        .map(command -> command.text))
                .hasSize(3)
                .noneMatch(text -> text.endsWith("HubCard.ui") || text.endsWith("HubPerson.ui"));
        assertThat(lastSent().keySet())
                .contains(
                        "#HubList[0] #Waiting[1] #Late.Anchor",
                        "#HubList[0] #Waiting[1] #State.Style",
                        "#HubList[0] #Waiting[1] #Title.Text",
                        "#HubList[0] #Waiting[2] #Picture.Visible",
                        "#HubList[0] #Waiting[2] #Answers[0] #Act.Text");
    }

    @Test
    void aLookOtherThanSlateDrawsTheGoalPeopleAndWaitingCountAsDrawn() {
        post(Duration.ofMinutes(5));
        platform.players.join("Bob");
        platform.players.join("Cy");
        ControlCoreApi.get()
                .hub()
                .tracking()
                .track(
                        ana.id(),
                        Tracked.of("vampires:trunks", Text.of("Trunks"), Text.of("Cut"))
                                .withProgress(14, 20));
        HubPageTab tab = tab("controlcore:home", new Look("Grimoire"));

        tab.redraw("");

        Map<String, String> set = lastSent();
        assertThat(set.entrySet())
                .anyMatch(e -> e.getKey().endsWith("#Tracked[1] #Value.Text")
                        && e.getValue().contains("14 of 20"))
                .anyMatch(e -> e.getKey().endsWith("#Waiting[0] #Count.Text")
                        && e.getValue().contains("1"))
                .anyMatch(e -> e.getKey().endsWith("#Squares[1] #Square.TooltipText")
                        && e.getValue().contains("Cy"));
        assertThat(set.keySet()).anyMatch(key -> key.endsWith("#Waiting[0] #Count.Visible"));
        assertThat(set.keySet()).anyMatch(key -> key.endsWith("#Tracked[1] #Answers[0] #Act.Text"));
    }

    @Test
    void comingUpIsRowsWithTheirTimesAndStillOpensTheWholeList() {
        ControlCoreApi.get()
                .hub()
                .upcoming()
                .post(Upcoming.of("vampires:moon", Text.of("Moon"), platform.clock.now.plus(Duration.ofMinutes(40))));
        HubPageTab tab = tab("controlcore:home", new Look("Grimoire"));

        tab.redraw("");

        assertThat(lastSent().entrySet())
                .anyMatch(e -> e.getKey().endsWith("#ComingUp[1] #Text.Text")
                        && e.getValue().contains("Moon"))
                .anyMatch(e -> e.getKey().endsWith("#ComingUp[1] #Value.Text")
                        && e.getValue().contains("40"));
        assertThat(Arrays.stream(bound.getEvents()))
                .anyMatch(
                        event -> event.selector.endsWith("#ComingUp[2] #Open") && event.data.contains("upcoming/list"));
        PanelAction open = click("upcoming/list", "");
        open.section = "controlcore:home";
        tab.handle(open);
        assertThat(lastSent().values()).anyMatch(data -> data.contains("Track"));
    }

    @Test
    void aModsBarShowsItsNumbersWhateverItsId() {
        ControlCoreApi.get()
                .hub()
                .pages()
                .register(
                        "vampires",
                        0,
                        HubPage.of(
                                "vampires:blood",
                                Text.of("Blood"),
                                who -> List.of(new net.ofatech.controlcore.domain.model.hub.HubElement.Progress(
                                        "blood//time", Text.of("Blood"), 3, 10))));
        HubPageTab tab = tab("vampires:blood");

        tab.redraw("");

        assertThat(lastSent().entrySet())
                .anyMatch(
                        e -> e.getKey().endsWith("#Value.Text") && e.getValue().contains("3 / 10"));
    }

    /** The client binds after it has applied every command, so a selector must still find the same element then. */
    @Test
    void everyClickOnHomeIsStillFoundOnceThePageIsDrawn() {
        for (HomeCard.Place place : HomeCard.Place.values()) {
            ControlCoreApi.get()
                    .hub()
                    .home()
                    .register(
                            "vampires",
                            0,
                            HomeCard.of("vampires:" + place.name().toLowerCase(Locale.ROOT), who -> button())
                                    .withPlace(place));
        }
        ControlCoreApi.get().hub().home().register("vampires", 0, HomeCard.of("vampires:rest", who -> button()));
        ControlCoreApi.get().hub().shortcuts().add(Shortcut.of("Day", "time set day"));
        post(Duration.ofMinutes(5));

        for (String id : List.of("slate", "grimoire", "blood-moon", "azure")) {
            Look look = Look.of(id);
            platform.commands.run("cc-hub", ana, Map.of("page", "controlcore:home"));
            HubPageTab tab = new HubPageTab(look, platform.controlPanel.lastContent, ana.id(), host(), platform.log);
            UICommandBuilder commands = new UICommandBuilder();
            UIEventBuilder events = new UIEventBuilder();
            tab.build(commands, events);

            Element page = new Element("");
            page.children.add(new Element("HubList"));
            Map<String, Element> setOn = new HashMap<>();
            for (CustomUICommand command : commands.getCommands()) {
                if (command.type == CustomUICommandType.Append) {
                    Element into = page.find(command.selector);
                    assertThat(into).as(id + " append into " + command.selector).isNotNull();
                    into.children.addAll(parse(look, command.text).children);
                } else if (command.type == CustomUICommandType.Set && command.selector.startsWith("#HubList")) {
                    String element = command.selector.substring(0, command.selector.lastIndexOf('.'));
                    // A property of a property, such as an anchor's width, is not an element.
                    setOn.put(element, page.find(element));
                }
            }
            assertThat(events.getEvents()).hasSizeGreaterThan(5);
            for (var event : events.getEvents()) {
                if (event.selector.startsWith("#HubList")) {
                    assertThat(page.find(event.selector))
                            .as(id + " " + event.selector)
                            .isNotNull();
                }
            }
            setOn.forEach((selector, element) ->
                    assertThat(page.find(selector)).as(id + " " + selector).isSameAs(element));
        }
    }

    private static Card button() {
        return Card.of("card", Text.of("Card"), Text.of("")).withButton(HubButton.of("go", Text.of("Go")));
    }

    /** As much of a .ui file as a selector needs: which element with which id holds which. */
    private static final class Element {
        final String id;
        final List<Element> children = new ArrayList<>();

        Element(String id) {
            this.id = id;
        }

        Element find(String selector) {
            Element at = this;
            for (String step : selector.split(" ")) {
                Matcher part = Pattern.compile("#(\\w+)(?:\\[(\\d+)])?").matcher(step);
                if (!part.matches()) {
                    return null;
                }
                at = at.first(part.group(1));
                if (at != null && part.group(2) != null) {
                    int child = Integer.parseInt(part.group(2));
                    at = child < at.children.size() ? at.children.get(child) : null;
                }
                if (at == null) {
                    return null;
                }
            }
            return at;
        }

        private Element first(String wanted) {
            for (Element child : children) {
                Element found = child.id.equals(wanted) ? child : child.first(wanted);
                if (found != null) {
                    return found;
                }
            }
            return null;
        }
    }

    private static Element parse(Look look, String layout) {
        String name = layout.substring(layout.lastIndexOf('/') + 1);
        InputStream own = Element.class.getResourceAsStream("/looks/" + look.folder() + "/layouts/" + name);
        try (InputStream in = own != null ? own : Element.class.getResourceAsStream("/looks/layouts/" + name)) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)//.*$", "");
            Deque<Element> open = new ArrayDeque<>(List.of(new Element("")));
            Element root = open.peek();
            int line = 0;
            for (int at = 0; at < text.length(); at++) {
                char c = text.charAt(at);
                if (c == '{') {
                    Matcher id = Pattern.compile("#(\\w+)\\s*$").matcher(text.substring(line, at));
                    Element element = new Element(id.find() ? id.group(1) : "");
                    open.peek().children.add(element);
                    open.push(element);
                } else if (c == '}') {
                    open.pop();
                }
                if (c == '{' || c == '}' || c == ';') {
                    line = at + 1;
                }
            }
            return root;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void post(Duration left) {
        ControlCoreApi.get()
                .hub()
                .waiting()
                .post(
                        ana.id(),
                        WaitingItem.of("vampires:invite", "Someone:Vampires", Text.of("Invite"), Text.of(""))
                                .until(platform.clock.now.plus(left)));
    }

    private HubPageTab tab(String page) {
        return tab(page, Look.SLATE);
    }

    private HubPageTab tab(String page, Look look) {
        platform.commands.run("cc-hub", ana, Map.of("page", page));
        HubPageTab tab = new HubPageTab(look, platform.controlPanel.lastContent, ana.id(), host(), platform.log);
        bound = new UIEventBuilder();
        tab.build(new UICommandBuilder(), bound);
        return tab;
    }

    private static PanelAction click(String element, String card) {
        PanelAction action = new PanelAction();
        action.name = "HubClick";
        action.section = CLAN;
        action.item = card;
        action.id = element;
        return action;
    }

    private Map<String, String> lastSent() {
        Map<String, String> set = new HashMap<>();
        Arrays.stream(sent.getLast().getCommands())
                .filter(command -> command.data != null)
                .forEach((CustomUICommand command) -> set.put(command.selector, command.data));
        return set;
    }

    private Host host() {
        return (Host) Proxy.newProxyInstance(
                HubPageDrawTest.class.getClassLoader(), new Class<?>[] {Host.class}, (proxy, method, args) -> {
                    if (method.getName().equals("send") || method.getName().equals("showHub")) {
                        sent.add((UICommandBuilder) args[0]);
                    }
                    if (method.getReturnType() == Optional.class) {
                        return Optional.empty();
                    }
                    return method.getReturnType() == boolean.class ? false : null;
                });
    }
}
