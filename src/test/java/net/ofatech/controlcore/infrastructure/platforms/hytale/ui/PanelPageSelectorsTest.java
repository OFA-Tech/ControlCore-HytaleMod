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
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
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
import net.ofatech.controlcore.domain.model.hub.Upcoming;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.hud.Overlay;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;
import net.ofatech.controlcore.domain.model.hud.TrackedBox;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.fakes.FakePlatform;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
    private PlayerInfo ben;
    /** Every layout file a test drew, so that a screen it stops reaching fails instead of passing unchecked. */
    private final Set<String> drawn = new TreeSet<>();

    /** What was written into boxes, to see that each seeded entry reached a screen. */
    private final StringBuilder written = new StringBuilder();

    @TempDir
    Path files;

    private static final int MINIMUM_CONTROLS = 220;
    /** How many presses deep from a freshly opened panel. */
    private static final int DEPTH = 3;

    private static final Map<String, Element> LAYOUTS = new HashMap<>();

    @BeforeEach
    void start() throws IOException {
        platform.modCatalog.add("Someone:Vampires", false);
        platform.commandPaths.command("warp").sub("go");
        platform.backups.universe = Files.createDirectories(files.resolve("universe/worlds/default"));
        Files.writeString(platform.backups.universe.resolve("a.txt"), "a");
        platform.backups.directory = Optional.of(files.resolve("backups"));
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
        ben = platform.players.join("Ben");
        // Ben can be warned and reported only while he is not an admin
        platform.deniedNodesFor.put(ben.id(), List.of("admin", "settings"));
        var api = ControlCoreApi.get();
        api.hub().shortcuts().add(Shortcut.of("Day", "time set day"));
        assertThat(api.settings()
                        .register(SettingDefinition.server("vampires", "ratio", SettingType.decimal(0, 1), 0.5))
                        .isSuccess())
                .isTrue();
        seedHub();
        for (String[] seed : new String[][] {
            {"cc-snapshot-save", "name", "one"},
            {"cc-profile-mark", "snapshot", "one"},
            {"cc-report", "player", "Ben", "reason", "cheating"},
            {"cc-ban", "player", "Ben", "length", "1d", "reason", "no"},
            {"cc-alias-add", "name", "d", "command", "warp go"},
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
        assertThat(api.moderation().actingFor(ana.id()).warn(ben.id(), "first").isSuccess())
                .isTrue();
        assertThat(api.backups().create().join().isSuccess()).isTrue();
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
        assertThat(hub.upcoming()
                        .post(Upcoming.of("vampires:moon", Text.of("Moon"), platform.clock.now.plusSeconds(2400)))
                        .isSuccess())
                .isTrue();
        hub.waiting()
                .post(ana.id(), WaitingItem.of("vampires:invite", "Someone:Vampires", Text.of("Invite"), Text.of("")));
    }

    @AfterEach
    void shutDown() {
        runtime.shutdown();
    }

    @ParameterizedTest
    @ValueSource(strings = {"slate", "grimoire", "blood-moon", "azure"})
    void everySelectorOfThePanelFindsOneBox(String id) throws Exception {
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
        assertThat(seen).as("controls reached").hasSizeGreaterThan(MINIMUM_CONTROLS);
        for (String seeded : new String[] {"first", "cheating", "warp go"}) {
            assertThat(written.toString())
                    .as("the warning, report and alias seeds")
                    .contains(seeded);
        }
        assertThat(drawn)
                .contains("PlayerProfile.ui", "PlayerFact.ui", "BackupRow.ui", "RuleRow.ui", "SettingDecimalRow.ui");
        if (!look.equals(Look.SLATE)) {
            assertThat(drawn).contains("HomeTracked.ui", "HomeLine.ui", "HomeOpen.ui", "HomeWaiting.ui");
        }
        assertThat(platform.log.lines).noneMatch(line -> line.startsWith("ERROR"));
        assertThat(faults).isEmpty();
    }

    /** The pages and boxes the panel never opens itself. Their classes are not visible from here. */
    @ParameterizedTest
    @ValueSource(strings = {"slate", "grimoire", "blood-moon", "azure"})
    void everySelectorOfTheKeyPagesAndTheOnScreenBoxesFindsOneBox(String id) throws Exception {
        Look look = Look.of(id);
        PlayerRef viewer = viewer();
        platform.commands.run("cc-hub", ana, Map.of());
        Translator tr = platform.controlPanel.lastContent.translator();
        String input = "input.KeyProbePage";
        for (Object target : type(input + "$Target").getEnumConstants()) {
            Drawn screen = new Drawn(look);
            screen.page(make(input, look, viewer, target, platform.log));
        }
        for (boolean anyKey : new boolean[] {true, false}) {
            BooleanSupplier any = () -> anyKey;
            Consumer<Optional<String>> done = key -> {};
            new Drawn(look).page(make("input.KeyCapturePage", look, viewer, tr, any, done));
        }
        List<Overlay.Line> lines = Arrays.stream(ToastLevel.values())
                .map(level -> new Overlay.Line("t", "x", level))
                .toList();
        for (String corner : List.of(Overlay.TOP_RIGHT, Overlay.TOP_LEFT, Overlay.BOTTOM_RIGHT)) {
            for (String place : List.of(Overlay.UNDER_COMPASS, Overlay.BOTTOM)) {
                Overlay overlay = new Overlay(lines, corner, lines, place);
                Drawn screen = new Drawn(look);
                screen.hud(make("player.HytaleOverlayDisplay$OverlayHud", viewer, look, overlay));
                screen.update("fill", look, overlay);
            }
        }
        Optional<TrackedBox> box = Optional.of(new TrackedBox("t", "l", "1 of 2", 0.5, "1 min"));
        Drawn screen = new Drawn(look);
        screen.hud(make("player.HytaleOverlayDisplay$BoxHud", viewer, look, box));
        screen.update("fillBox", box);
        screen.update("fillBox", Optional.empty());
        assertThat(drawn)
                .contains(
                        "KeyProbe.ui",
                        "KeyCapture.ui",
                        "Overlay.ui",
                        "OverlayToast.ui",
                        "OverlayWarning.ui",
                        "TrackedBox.ui");
        assertThat(faults).isEmpty();
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName("net.ofatech.controlcore.infrastructure.platforms.hytale." + name);
    }

    private static Object make(String name, Object... args) throws Exception {
        Constructor<?> constructor = type(name).getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return constructor.newInstance(args);
    }

    private static void call(Class<?> owner, Object target, String name, Object... args) throws Exception {
        Method method = Arrays.stream(owner.getDeclaredMethods())
                .filter(found -> found.getName().equals(name) && found.getParameterCount() == args.length)
                .findFirst()
                .orElseThrow();
        method.setAccessible(true);
        method.invoke(target, args);
    }

    private PlayerRef viewer() throws Exception {
        Field unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        Object raw = unsafe.get(null);
        PlayerRef viewer = (PlayerRef)
                raw.getClass().getMethod("allocateInstance", Class.class).invoke(raw, PlayerRef.class);
        set(viewer, "uuid", UUID.fromString(ana.id().toString().replaceAll(".*?([0-9a-f]{8}-[0-9a-f-]{27}).*", "$1")));
        set(viewer, "username", "Ana");
        return viewer;
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = PlayerRef.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static String action(String data) {
        Matcher name = Pattern.compile("\"Action\":\\s*\"([^\"]*)\"").matcher(data);
        return name.find() ? name.group(1) : data;
    }

    private final class Drawn {
        private final Look look;
        private final Element root = new Element("");
        private final Map<String, Set<Element>> index = new HashMap<>();
        private ControlPanelPage page;
        private final Map<String, String> offered = new LinkedHashMap<>();
        private String at = "open";
        /** What the page put on the world's queue; it runs after what is being sent has arrived. */
        private final Deque<Runnable> queued = new ArrayDeque<>();

        Drawn(Look look) {
            this.look = look;
        }

        Map<String, String> open() throws Exception {
            platform.commands.run("cc-hub", ana, Map.of());
            page = mock(
                    ControlPanelPage.class,
                    withSettings()
                            .useConstructor(
                                    look,
                                    viewer(),
                                    platform.controlPanel.lastRequest,
                                    platform.controlPanel.lastContent,
                                    platform.controlPanel.lastTab,
                                    platform.controlPanel.listener(ana.id()),
                                    platform.log)
                            .stubOnly()
                            .defaultAnswer(this::answer));
            redraw();
            runQueued();
            return new LinkedHashMap<>(offered);
        }

        private void runQueued() {
            while (!queued.isEmpty()) {
                queued.remove().run();
            }
        }

        /** A page other than the panel, drawn once. */
        void page(Object other) throws Exception {
            UICommandBuilder commands = new UICommandBuilder();
            UIEventBuilder events = new UIEventBuilder();
            call(other.getClass(), other, "build", null, commands, events, null);
            apply(commands, events);
        }

        void hud(Object hud) throws Exception {
            UICommandBuilder commands = new UICommandBuilder();
            call(hud.getClass(), hud, "build", commands);
            apply(commands, null);
        }

        /** What a box already on screen is sent afterwards. */
        void update(String method, Object... args) throws Exception {
            UICommandBuilder commands = new UICommandBuilder();
            Object[] all = new Object[args.length + 1];
            all[0] = commands;
            System.arraycopy(args, 0, all, 1, args.length);
            call(type("player.HytaleOverlayDisplay"), null, method, all);
            apply(commands, null);
        }

        Map<String, String> press(String data) throws IOException {
            offered.clear();
            at = data;
            PanelAction action =
                    PanelAction.CODEC.decodeJson(new RawJsonReader(typed(data).toCharArray()), new ExtraInfo());
            page.handleDataEvent(null, null, action);
            runQueued();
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
                case "later" -> queued.add((Runnable) args[0]);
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
                    case Set -> {
                        written.append(command.data);
                        find(selector.substring(0, idEnd(selector)), command.type.name());
                    }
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
            drawn.add(name);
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
