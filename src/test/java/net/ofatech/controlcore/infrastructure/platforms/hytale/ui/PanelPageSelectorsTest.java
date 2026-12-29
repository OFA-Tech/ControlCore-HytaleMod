package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import com.hypixel.hytale.codec.ExtraInfo;
import com.hypixel.hytale.codec.util.RawJsonReader;
import com.hypixel.hytale.protocol.packets.interface_.CustomUICommand;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBinding;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.runtime.ModRuntime;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement.*;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.model.hub.Tracked;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.fakes.FakePlatform;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;

/**
 * The client disconnects on a selector that finds nothing, and sets or binds the wrong box when two boxes share the
 * id it reaches for. Draws the whole panel in every look, presses what it binds, and presses what that drew.
 */
class PanelPageSelectorsTest {

    private final FakePlatform platform = new FakePlatform();
    private final ModRuntime runtime = new ModRuntime(platform, PanelPageSelectorsTest.class.getClassLoader());
    private final Set<String> faults = new TreeSet<>();
    private PlayerInfo ana;
    private static final int MINIMUM_CONTROLS = 200;
    /** How many presses deep from a freshly opened panel. Three finds about 30 more in each look and adds a few seconds. */
    private static final int DEPTH = 2;

    private static final Map<String, Element> LAYOUTS = new HashMap<>();

    @BeforeEach
    void start() {
        platform.modCatalog.add("Someone:Vampires", false);
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
        platform.players.join("Ben");
        ControlCoreApi.get().hub().shortcuts().add(Shortcut.of("Day", "time set day"));
        platform.commands.run("cc-snapshot-save", ana, Map.of("name", "one"));
        seedHub();
        for (String[] seed : new String[][] {
            {"cc-ban", "player", "Ben", "length", "1d", "reason", "no"},
            {"cc-announce-add", "name", "hi", "text", "hi", "minutes", "5"},
            {"cc-rule-add", "rule", "name=hi;when=join;do=toast-all:hi"}
        }) {
            Map<String, Object> args = new LinkedHashMap<>();
            for (int i = 1; i < seed.length; i += 2) {
                args.put(seed[i], seed[i + 1]);
            }
            assertThat(platform.commands.run(seed[0], ana, args).toString())
                    .as(seed[0])
                    .startsWith("Success");
        }
    }

    private void seedHub() {
        var hub = ControlCoreApi.get().hub();
        Card button = Card.of("card", Text.of("Card"), Text.of("")).withButton(HubButton.of("go", Text.of("Go")));
        for (HomeCard.Place place : HomeCard.Place.values()) {
            String id = "vampires:" + place.name().toLowerCase(Locale.ROOT);
            hub.home().register("vampires", 0, HomeCard.of(id, who -> button).withPlace(place));
        }
        hub.home().register("vampires", 0, HomeCard.of("vampires:rest", who -> button));
        hub.pages()
                .register(
                        "vampires",
                        0,
                        HubPage.of(
                                "vampires:clan",
                                Text.of("Clan"),
                                who -> List.of(
                                        Heading.of("h", Text.of("H")),
                                        Paragraph.of("t", Text.of("T")),
                                        Fact.of("f", Text.of("F"), Text.of("1")),
                                        Progress.of("p", Text.of("P"), 1, 2),
                                        Card.of("c", Text.of("C"), Text.of("B")),
                                        Person.of("who", ana, Text.of("Me")),
                                        Items.of("i", List.of(Text.of("a"))),
                                        Buttons.of("b", HubButton.of("go", Text.of("Go"))),
                                        Toggle.of("o", Text.of("O"), true),
                                        Slider.of("s", Text.of("S"), 1, 0, 2, 1),
                                        Dropdown.of("d", Text.of("D"), "a", Map.of("a", Text.of("A"))),
                                        net.ofatech.controlcore.domain.model.hub.HubElement.Field.of(
                                                "e", Text.of("E"), "x", 10),
                                        CardGrid.of("grid", List.of(Card.of("in", Text.of("In"), Text.of("")))),
                                        CardGrid.of("none", List.of()))));
        hub.tracking()
                .track(
                        ana.id(),
                        Tracked.of("vampires:trunks", Text.of("Trunks"), Text.of("Cut"))
                                .withProgress(14, 20));
        hub.waiting()
                .post(ana.id(), WaitingItem.of("vampires:invite", "Someone:Vampires", Text.of("Invite"), Text.of("")));
    }

    @AfterEach
    void shutDown() {
        runtime.shutdown();
    }

    @Test
    void everySelectorFindsOneBoxInEveryLook() throws Exception {
        for (String id : List.of("slate", "grimoire", "blood-moon", "azure")) {
            Look look = Look.of(id);
            Set<String> seen = new TreeSet<>();
            Deque<List<String>> paths = new ArrayDeque<>(List.of(List.of()));
            while (!paths.isEmpty()) {
                List<String> path = paths.remove();
                Drawn page = new Drawn(look);
                Map<String, String> offered = page.open();
                for (String press : path) {
                    offered = page.press(press);
                }
                page.close();
                if (path.size() < DEPTH) {
                    offered.forEach((data, selector) -> {
                        String kind = selector.replaceAll("\\[\\d+]", "")
                                + (data.contains("HubClick") || data.contains("Tab:") || data.contains("Page")
                                        ? data.replaceAll("[0-9a-f-]{36}", "")
                                        : action(data));
                        if (seen.add(kind)) {
                            List<String> next = new ArrayList<>(path);
                            next.add(data);
                            paths.add(next);
                        }
                    });
                }
            }
            assertThat(seen).as(id + " controls reached").hasSizeGreaterThan(MINIMUM_CONTROLS);
        }
        assertThat(platform.log.lines).noneMatch(line -> line.startsWith("ERROR"));
        assertThat(faults).isEmpty();
    }

    private static String action(String data) {
        Matcher name = Pattern.compile("\"Action\":\\s*\"([^\"]*)\"").matcher(data);
        return name.find() ? name.group(1) : data;
    }

    private final class Drawn {
        private final Look look;
        private final Element root = new Element("");
        private final Map<String, Set<Element>> index = new HashMap<>();
        private final ControlPanelPage page;
        private final Map<String, String> offered = new LinkedHashMap<>();
        private String at = "open";

        Drawn(Look look) throws Exception {
            this.look = look;
            platform.commands.run("cc-hub", ana, Map.of());
            Field unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            unsafe.setAccessible(true);
            Object raw = unsafe.get(null);
            PlayerRef viewer = (PlayerRef)
                    raw.getClass().getMethod("allocateInstance", Class.class).invoke(raw, PlayerRef.class);
            set(
                    viewer,
                    "uuid",
                    UUID.fromString(ana.id().toString().replaceAll(".*?([0-9a-f]{8}-[0-9a-f-]{27}).*", "$1")));
            set(viewer, "username", "Ana");
            page = mock(
                    ControlPanelPage.class,
                    withSettings()
                            .useConstructor(
                                    look,
                                    viewer,
                                    platform.controlPanel.lastRequest,
                                    platform.controlPanel.lastContent,
                                    platform.controlPanel.lastTab,
                                    platform.controlPanel.listener(ana.id()),
                                    platform.log)
                            .stubOnly()
                            .defaultAnswer(this::answer));
        }

        private void set(Object target, String name, Object value) throws Exception {
            Field field = PlayerRef.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        }

        Map<String, String> open() {
            redraw();
            return new LinkedHashMap<>(offered);
        }

        Map<String, String> press(String data) throws IOException {
            offered.clear();
            at = data;
            PanelAction action =
                    PanelAction.CODEC.decodeJson(new RawJsonReader(typed(data).toCharArray()), new ExtraInfo());
            page.handleDataEvent(null, null, action);
            return new LinkedHashMap<>(offered);
        }

        /** The real page, except that what it would send to the client is applied to the boxes here. */
        private Object answer(InvocationOnMock call) throws Throwable {
            Object[] args = call.getArguments();
            switch (call.getMethod().getName()) {
                case "send" -> apply((UICommandBuilder) args[0], (UIEventBuilder) args[1]);
                case "sendUpdate" ->
                    apply((UICommandBuilder) args[0], args.length == 3 ? (UIEventBuilder) args[1] : null);
                case "rebuild" -> redraw();
                case "close" -> {}
                default -> {
                    return call.callRealMethod();
                }
            }
            return null;
        }

        private void redraw() {
            root.children.clear();
            index.clear();
            UICommandBuilder commands = new UICommandBuilder();
            UIEventBuilder events = new UIEventBuilder();
            page.build(null, commands, events, null);
            apply(commands, events);
        }
        /** Ends the page's subscriptions, or the fake server keeps every page ever opened. */
        void close() {
            page.onDismiss(null, null);
            // the mock's answer holds this object, so Mockito would keep every page alive
            Mockito.framework().clearInlineMock(page);
        }

        /** What the client would send: the value in place of the selector it is read from. */
        private String typed(String data) {
            return data.replaceAll("(\"@(?:Number|Decimal|Slide)\\w*\":\\s*)\"#[^\"]*\"", "$11")
                    .replaceAll("(\"@(?:Checked|On)\\w*\":\\s*)\"#[^\"]*\"", "$1true")
                    .replaceAll("(\"@\\w+\":\\s*)\"#[^\"]*\"", "$1\"x\"");
        }

        private void apply(UICommandBuilder commands, UIEventBuilder events) {
            for (CustomUICommand command : commands.getCommands()) {
                String selector = command.selector;
                switch (command.type) {
                    case Append, InsertBefore -> place(command, layout(command.text));
                    case AppendInline, InsertBeforeInline -> place(command, parse(command.text));
                    case Set -> find(selector.substring(0, idEnd(selector)), command.type.name());
                    case Clear -> {
                        Element box = find(selector, command.type.name());
                        if (box != null) {
                            box.children.forEach(this::forget);
                            box.children.clear();
                        }
                    }
                    case Remove -> {
                        Element box = find(selector, command.type.name());
                        if (box != null) {
                            forget(box);
                            box.parent.children.remove(box);
                        }
                    }
                }
            }
            if (events == null) {
                return;
            }
            for (CustomUIEventBinding event : events.getEvents()) {
                find(event.selector, "bind");
                if (event.data != null) {
                    Matcher read =
                            Pattern.compile("\"@\\w+\":\\s*\"(#[^\"]+)\"").matcher(event.data);
                    while (read.find()) {
                        find(read.group(1).substring(0, idEnd(read.group(1))), "read");
                    }
                    offered.put(event.data, event.selector);
                }
            }
        }

        private void place(CustomUICommand command, Element drawn) {
            boolean before = command.type.name().startsWith("InsertBefore");
            Element box = command.selector == null ? root : find(command.selector, command.type.name());
            if (box == null) {
                return;
            }
            Element into = before ? box.parent : box;
            int at = before ? into.children.indexOf(box) : into.children.size();
            for (Element child : drawn.children) {
                child.parent = into;
                into.children.add(at++, child);
                remember(child);
            }
        }

        private Element layout(String path) {
            String name = path.substring(path.lastIndexOf('/') + 1);
            return LAYOUTS.computeIfAbsent(look.folder() + "/" + name, key -> read(name))
                    .copy();
        }

        private Element read(String name) {
            InputStream own = getClass().getResourceAsStream("/looks/" + look.folder() + "/layouts/" + name);
            try (InputStream in = own != null ? own : getClass().getResourceAsStream("/looks/layouts/" + name)) {
                return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private void remember(Element box) {
            index.computeIfAbsent(box.id, id -> new LinkedHashSet<>()).add(box);
            box.children.forEach(this::remember);
        }

        private void forget(Element box) {
            index.getOrDefault(box.id, Set.of()).remove(box);
            box.children.forEach(this::forget);
        }

        private Element find(String selector, String why) {
            List<Element> found = List.of(root);
            for (String step : selector.split(" ")) {
                Matcher part = Pattern.compile("#(\\w+)(?:\\[(\\d+)])?").matcher(step);
                if (!part.matches()) {
                    if (step.matches("\\[\\d+]")) {
                        continue;
                    }
                    faults.add(look.folder() + " unread selector " + selector);
                    return null;
                }
                List<Element> next = new ArrayList<>();
                for (Element box : found) {
                    // the whole page is large and looked up by id; anything inside it is small enough to walk
                    if (box == root) {
                        index.getOrDefault(part.group(1), Set.of()).stream()
                                .limit(2)
                                .forEach(next::add);
                    } else {
                        box.all(part.group(1), next);
                    }
                }
                if (next.size() > 1) {
                    faults.add(look.folder() + " " + why + " two boxes #" + part.group(1) + " in " + plain(selector));
                }
                if (next.isEmpty()) {
                    faults.add(look.folder() + " " + why + " nothing at " + plain(selector) + " after " + at);
                    return null;
                }
                Element first = next.getFirst();
                if (part.group(2) != null) {
                    int child = Integer.parseInt(part.group(2));
                    if (child >= first.children.size()) {
                        faults.add(look.folder() + " " + why + " no child " + selector + " after " + at);
                        return null;
                    }
                    first = first.children.get(child);
                }
                found = List.of(first);
            }
            return found.getFirst();
        }
    }

    private static int idEnd(String selector) {
        Matcher property = Pattern.compile("\\.\\w").matcher(selector);
        return property.find() ? property.start() : selector.length();
    }

    private static String plain(String selector) {
        return selector.replaceAll("\\[\\d+]", "[]");
    }

    private static final class Element {
        final String id;
        final List<Element> children = new ArrayList<>();
        Element parent;

        Element(String id) {
            this.id = id;
        }

        Element copy() {
            Element copy = new Element(id);
            for (Element child : children) {
                Element own = child.copy();
                own.parent = copy;
                copy.children.add(own);
            }
            return copy;
        }

        void all(String wanted, List<Element> found) {
            for (Element child : children) {
                if (child.id.equals(wanted)) {
                    found.add(child);
                }
                child.all(wanted, found);
            }
        }
    }

    /** As much of a .ui file as a selector needs: which element with which id holds which. */
    private static Element parse(String layout) {
        String text = layout.replaceAll("(?m)//.*$", "");
        Element root = new Element("");
        Deque<Element> open = new ArrayDeque<>(List.of(root));
        int line = 0;
        for (int at = 0; at < text.length(); at++) {
            char c = text.charAt(at);
            if (c == '{') {
                Matcher id = Pattern.compile("#(\\w+)\\s*$").matcher(text.substring(line, at));
                Element element = new Element(id.find() ? id.group(1) : "");
                element.parent = open.peek();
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
    }
}
