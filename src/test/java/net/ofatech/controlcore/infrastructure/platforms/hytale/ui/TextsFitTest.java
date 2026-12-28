package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Measures the fixed texts in every language with the letter widths of Hytale 0.8.3's own font. */
class TextsFitTest {

    private static final Path LAYOUTS = Path.of("src/main/resources/looks/layouts");
    private static final Path PAGES =
            Path.of("src/main/java/net/ofatech/controlcore/infrastructure/platforms/hytale/ui");
    private static final Path LANGUAGES = Path.of("src/main/resources/Server/Languages");

    /** Hytale's text buttons shrink their text to this size and then cut it off. */
    private static final int BUTTON_SIZE = 12;

    private static final int BUTTON_PADDING = 32;
    private static final int LABEL_SIZE = 13;
    /** Menu width without the edge mark, the padding, the icon and the scroll bar. */
    private static final int MENU_NAME = 170 - 3 - 13 - 26 - 10;

    private static final int MENU_HEADING = 170 - 20 - 10;

    private static final Pattern LEAF = Pattern.compile("([$\\w.@]+)(?:\\s+#(\\w+))?\\s*\\{([^{}]*)\\}");
    private static final Pattern TEXT = Pattern.compile("@?Text(?: =|:) %([\\w.]+);");
    private static final Pattern WIDTH = Pattern.compile("Anchor: \\([^)]*Width: (\\d+)");
    private static final Pattern KEY = Pattern.compile("\"(controlcore\\.[\\w.]+)\"");

    private final Map<Character, double[]> letters = letters();

    @Test
    void everyButtonTextFitsItsButton() throws IOException {
        String pages = pages();
        List<String> tooLong = new ArrayList<>();
        int checked = 0;
        for (Leaf leaf : leaves()) {
            boolean segment = leaf.type.equals("TextButton");
            if ((!segment && !leaf.type.endsWith("TextButton")) || leaf.width < 0) {
                continue;
            }
            int room = segment ? leaf.width : leaf.width - BUTTON_PADDING;
            for (String key : leaf.keys(pages)) {
                checked++;
                texts(key).forEach((language, text) -> {
                    double needed = segment
                            ? width(text, LABEL_SIZE, true)
                            : width(text.toUpperCase(java.util.Locale.ROOT), BUTTON_SIZE, true);
                    if (!text.contains("{") && needed > room) {
                        tooLong.add("%s #%s %s '%s' needs %.0f, has %d"
                                .formatted(leaf.file, leaf.id, language, text, needed, room));
                    }
                });
            }
        }

        assertThat(checked).isGreaterThan(100);
        assertThat(tooLong).isEmpty();
    }

    /** A shared-menu page's button is HubButton.ui: 230 wide whatever its words are. */
    @Test
    void everySharedPageButtonTextFitsItsButton() throws IOException {
        Pattern button = Pattern.compile("(?:HubButton\\.of|\\bbutton)\\([^;]*?\"(controlcore\\.[\\w.]+)\"");
        List<String> tooLong = new ArrayList<>();
        int checked = 0;
        for (Path file : files(Path.of("src/main/java/net/ofatech/controlcore/application/hub"), ".java")) {
            Matcher found = button.matcher(Files.readString(file));
            while (found.find()) {
                checked++;
                texts(found.group(1)).forEach((language, text) -> {
                    double needed = width(text.toUpperCase(java.util.Locale.ROOT), BUTTON_SIZE, true);
                    if (!text.contains("{") && needed > 230 - BUTTON_PADDING) {
                        tooLong.add("%s %s '%s' needs %.0f".formatted(found.group(1), language, text, needed));
                    }
                });
            }
        }

        assertThat(checked).isGreaterThan(30);
        assertThat(tooLong).isEmpty();
    }

    @Test
    void everyOneLineLabelFitsItsWidth() throws IOException {
        List<String> tooLong = new ArrayList<>();
        int checked = 0;
        for (Leaf leaf : leaves()) {
            Matcher text = TEXT.matcher(leaf.body);
            boolean oneLine = leaf.body.contains("@NoteStyle") && leaf.body.contains("VerticalAlignment: Center");
            if (!leaf.type.equals("Label") || !oneLine || leaf.width < 0 || !text.find()) {
                continue;
            }
            checked++;
            texts(text.group(1)).forEach((language, shown) -> {
                double needed = width(shown, LABEL_SIZE, false);
                if (needed > leaf.width) {
                    tooLong.add(
                            "%s %s '%s' needs %.0f, has %d".formatted(leaf.file, language, shown, needed, leaf.width));
                }
            });
        }

        assertThat(checked).isGreaterThan(10);
        assertThat(tooLong).isEmpty();
    }

    @Test
    void everyMenuNameFitsInTwoLinesAndEveryHeadingWordInOne() {
        List<String> tooLong = new ArrayList<>();
        languages()
                .forEach((language, texts) -> texts.forEach((key, text) -> {
                    if (key.matches("controlcore\\.tabs\\.\\w+") && lines(text, LABEL_SIZE, MENU_NAME) > 2) {
                        tooLong.add(language + " menu name " + text);
                    }
                    if (key.startsWith("controlcore.hub.group.")
                            && lines(text.toUpperCase(java.util.Locale.ROOT), BUTTON_SIZE, MENU_HEADING) > 2) {
                        tooLong.add(language + " menu heading " + text);
                    }
                }));

        assertThat(tooLong).isEmpty();
    }

    /** Lines the text takes; far too many if one word alone is wider than the room. */
    private int lines(String text, int size, int room) {
        int lines = 1;
        double used = 0;
        for (String word : text.split(" ")) {
            double needed = width(word, size, true);
            if (needed > room) {
                return Integer.MAX_VALUE;
            }
            double after = used == 0 ? needed : used + width(" ", size, true) + needed;
            if (after > room) {
                lines++;
                after = needed;
            }
            used = after;
        }
        return lines;
    }

    private double width(String text, int size, boolean bold) {
        double sum = 0;
        for (char letter : text.toCharArray()) {
            assertThat(letters).as("letter widths, for '%s'", text).containsKey(letter);
            sum += letters.get(letter)[bold ? 1 : 0];
        }
        return sum * size;
    }

    private record Leaf(String file, String type, String id, String body, int width) {

        /** The text in the layout, and every text the page code gives an element with this id. */
        private List<String> keys(String pages) {
            List<String> keys = new ArrayList<>();
            Matcher own = TEXT.matcher(body);
            if (own.find()) {
                keys.add(own.group(1));
            }
            if (id != null) {
                Matcher set = Pattern.compile("#" + id + "\\.Text\",([^;]*);").matcher(pages);
                while (set.find()) {
                    Matcher key = KEY.matcher(set.group(1));
                    while (key.find()) {
                        keys.add(key.group(1));
                    }
                }
            }
            return keys;
        }
    }

    private static List<Leaf> leaves() throws IOException {
        List<Leaf> leaves = new ArrayList<>();
        for (Path file : files(LAYOUTS, ".ui")) {
            Matcher leaf = LEAF.matcher(Files.readString(file));
            while (leaf.find()) {
                Matcher width = WIDTH.matcher(leaf.group(3));
                leaves.add(new Leaf(
                        file.getFileName().toString(),
                        leaf.group(1),
                        leaf.group(2),
                        leaf.group(3),
                        width.find() ? Integer.parseInt(width.group(1)) : -1));
            }
        }
        return leaves;
    }

    private static String pages() throws IOException {
        StringBuilder code = new StringBuilder();
        for (Path file : files(PAGES, ".java")) {
            code.append(Files.readString(file));
        }
        return code.toString();
    }

    private static List<Path> files(Path folder, String ending) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(path -> path.toString().endsWith(ending))
                    .sorted()
                    .toList();
        }
    }

    private static Map<String, String> texts(String key) {
        Map<String, String> found = new TreeMap<>();
        languages().forEach((language, texts) -> {
            if (texts.containsKey(key)) {
                found.put(language, texts.get(key));
            }
        });
        assertThat(found).as(key).hasSize(3);
        return found;
    }

    private static final Map<String, Map<String, String>> LOADED = new TreeMap<>();

    private static Map<String, Map<String, String>> languages() {
        if (LOADED.isEmpty()) {
            for (String language : List.of("en-US", "pt-BR", "es-ES")) {
                Map<String, String> texts = new HashMap<>();
                for (String line : read(LANGUAGES.resolve(language).resolve("controlcore.lang"))) {
                    int split = line.indexOf(" = ");
                    if (split > 0 && !line.startsWith("#")) {
                        texts.put("controlcore." + line.substring(0, split), line.substring(split + 3));
                    }
                }
                LOADED.put(language, texts);
            }
        }
        return LOADED;
    }

    /** One line per letter: its code, its width in normal text and its width in bold, for a font size of 1. */
    private static Map<Character, double[]> letters() {
        Map<Character, double[]> widths = new HashMap<>();
        for (String line : read(Path.of("src/test/resources/letter-widths.txt"))) {
            String[] parts = line.split(" ");
            widths.put(
                    (char) Integer.parseInt(parts[0]),
                    new double[] {Double.parseDouble(parts[1]), Double.parseDouble(parts[2])});
        }
        return widths;
    }

    private static List<String> read(Path file) {
        try {
            return Files.readAllLines(file);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
