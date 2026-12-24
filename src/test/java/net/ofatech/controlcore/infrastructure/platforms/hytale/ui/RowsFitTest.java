package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Adds up the fixed widths in each row. Text without a width is not measured, so it still needs a look in game. */
class RowsFitTest {

    private static final Path LAYOUTS = Path.of("src/main/resources/looks/layouts");
    private static final int WINDOW = 1318;
    private static final int MENU = 170;
    private static final int BODY_PADDING = 32;
    private static final int LEGEND = 210;
    private static final int SCROLLBAR = 10;
    private static final int PAGE = WINDOW - MENU - BODY_PADDING;

    private static final Set<String> OWN_WINDOW =
            Set.of("ControlPanel.ui", "KeyCapture.ui", "KeyProbe.ui", "Overlay.ui", "OverlayToast.ui");
    private static final Set<String> BESIDE_THE_LEGEND = Set.of("ServerRows", "SettingsTab", "PlayerTab", "KeymapTab");
    /** Shown in place of its neighbour, never next to it: PlayersTab and ModsTab set one or the other. */
    private static final Set<String> SHOWN_INSTEAD = Set.of("PlayerRow.ui Unban", "ModDepRow.ui Name");

    private static final Pattern OPEN = Pattern.compile("^[$\\w.@]+(?:\\s+#(\\w+))?\\s*\\{$");
    private static final Pattern SIDE = Pattern.compile("(Width|Left|Right|Horizontal|Full): (\\d+)");

    @Test
    void everyRowFitsBesideTheMenu() throws IOException {
        List<String> tooWide = new ArrayList<>();
        for (Path file : layouts()) {
            String name = file.getFileName().toString();
            if (OWN_WINDOW.contains(name)) {
                continue;
            }
            int room = PAGE - SCROLLBAR - (name.startsWith("Setting") ? LEGEND : 0);
            check(name, parse(file), room, tooWide);
        }

        assertThat(tooWide).isEmpty();
    }

    @Test
    void everyBarOfThePanelFitsBesideTheMenu() throws IOException {
        Element panel = parse(LAYOUTS.resolve("ControlPanel.ui"));
        List<String> tooWide = new ArrayList<>();
        Element tabs = find(panel, "Tabs");
        for (Element tab : tabs.children) {
            check("ControlPanel.ui", tab, PAGE, tooWide);
        }
        for (String id : BESIDE_THE_LEGEND) {
            check("ControlPanel.ui", find(panel, id), PAGE - LEGEND, tooWide);
        }

        assertThat(tooWide).isEmpty();
    }

    private static void check(String file, Element element, int room, List<String> tooWide) {
        int inside = element.width >= 0 ? element.width : room;
        int content = element.content(file);
        if (content > inside) {
            tooWide.add("%s %s needs %d, has %d".formatted(file, element.path(), content, inside));
            return;
        }
        for (Element child : element.children) {
            check(file, child, inside - element.padding - child.margin, tooWide);
        }
    }

    private static final class Element {

        private final Element parent;
        private final String id;
        private final List<Element> children = new ArrayList<>();
        private boolean row;
        private int width = -1;
        private int margin;
        private int padding;

        private Element(Element parent, String id) {
            this.parent = parent;
            this.id = id;
        }

        private int content(String file) {
            int widest = 0;
            int sum = 0;
            for (Element child : children) {
                if (SHOWN_INSTEAD.contains(file + " " + child.id)) {
                    continue;
                }
                int needed = (child.width >= 0 ? child.width : child.content(file)) + child.margin;
                sum += needed;
                widest = Math.max(widest, needed);
            }
            return (row ? sum : widest) + padding;
        }

        private String path() {
            String own = id.isEmpty() ? "" : "#" + id;
            return parent == null ? own : (parent.path() + " " + own).strip();
        }
    }

    private static Element find(Element element, String id) {
        if (element.id.equals(id)) {
            return element;
        }
        return element.children.stream()
                .map(child -> find(child, id))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private static Element parse(Path file) throws IOException {
        Element root = new Element(null, "");
        Deque<Element> open = new ArrayDeque<>();
        open.push(root);
        for (String raw : Files.readAllLines(file)) {
            String line = raw.strip();
            Matcher start = OPEN.matcher(line);
            Element current = open.peek();
            if (start.matches()) {
                Element child = new Element(current, start.group(1) == null ? "" : start.group(1));
                current.children.add(child);
                open.push(child);
            } else if (line.equals("}")) {
                open.pop();
            } else if (line.startsWith("LayoutMode: Left")) {
                current.row = true;
            } else if (line.startsWith("Anchor:")) {
                Matcher side = SIDE.matcher(line);
                while (side.find()) {
                    int pixels = Integer.parseInt(side.group(2));
                    switch (side.group(1)) {
                        case "Width" -> current.width = pixels;
                        case "Left", "Right" -> current.margin += pixels;
                        default -> {}
                    }
                }
            } else if (line.startsWith("Padding:")) {
                Matcher side = SIDE.matcher(line);
                while (side.find()) {
                    int pixels = Integer.parseInt(side.group(2));
                    current.padding +=
                            side.group(1).equals("Left") || side.group(1).equals("Right") ? pixels : 2 * pixels;
                }
            }
        }
        assertThat(open).as(file + " closes every element").hasSize(1);
        return root;
    }

    private static List<Path> layouts() throws IOException {
        try (Stream<Path> files = Files.list(LAYOUTS)) {
            return files.filter(path -> path.toString().endsWith(".ui"))
                    .sorted()
                    .toList();
        }
    }
}
