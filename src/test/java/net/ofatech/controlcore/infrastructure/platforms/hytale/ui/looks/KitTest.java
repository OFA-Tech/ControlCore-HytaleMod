package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class KitTest {

    private static final Path LOOKS = Path.of("src/main/resources/looks");
    private static final Path LAYOUTS = LOOKS.resolve("layouts");
    private static final Path SLATE = LOOKS.resolve("Slate/Kit.ui");
    private static final Path SOURCES = Path.of("src/main/java");
    private static final Path COLOURS_BEFORE = Path.of("src/test/resources/looks/slate-colours.txt");

    /** Low contrast that Slate already had before there were looks. Fix the colour, then remove it here; never add one. */
    private static final List<String> HARD_TO_READ_TODAY =
            List.of("Slate: BadgeInk on BadgeOp", "Slate: BadgeNoneInk on BadgeNone");

    private static final Pattern COLOUR = Pattern.compile("#[0-9a-fA-F]{6}\\b");
    private static final Pattern DEFINITION = Pattern.compile("(?ms)^@(\\w+) = (.*?);[ \\t]*(?://[^\\n]*)?$");
    private static final Pattern OWN_NAME = Pattern.compile("(?:(?<![.\\w])|(?<=\\.\\.\\.))@(\\w+)");
    private static final Pattern KIT_NAME = Pattern.compile("\\$K\\.@(\\w+)");
    private static final Pattern KIT_IN_JAVA = Pattern.compile("kit\\(\\),([^;]*)");
    private static final Pattern STRING = Pattern.compile("\"(\\w+)\"");
    private static final Pattern READ_ON =
            Pattern.compile("(?m)^@(\\w+) = (#[0-9a-fA-F]{6});[ \\t]*// on: ([\\w, ]+)$");
    private static final Pattern PICTURE = Pattern.compile(
            "(?m)^@(\\w+) = PatchStyle\\(TexturePath: \"([\\w-]+)\\.png\"[^\n]*\\); // fill: (#[0-9A-F]{6})$");
    private static final Pattern TEXT_COLOUR = Pattern.compile("TextColor: (?:\\$K\\.)?@(\\w+)");

    @Test
    void layoutsNameNoColour() {
        assertThat(files(LAYOUTS, ".ui"))
                .hasSizeGreaterThan(30)
                .allSatisfy(layout -> assertThat(all(COLOUR, read(layout)))
                        .as(layout.getFileName().toString())
                        .isEmpty());
    }

    @Test
    void slateStillResolvesToTheColoursItHadBefore() {
        Map<String, String> kit = definitions(read(SLATE));

        for (String line : read(COLOURS_BEFORE).strip().split("\n")) {
            String[] words = line.strip().split(" ");
            String text =
                    words[0].startsWith("@") ? expand(words[0], kit) : resolve(read(LAYOUTS.resolve(words[0])), kit);

            assertThat(all(COLOUR, text).stream().map(colour -> colour.group().toLowerCase(Locale.ROOT)))
                    .as(words[0])
                    .containsExactly(List.of(words).subList(1, words.length).toArray(String[]::new));
        }
    }

    @Test
    void everyKitNameUsedExists() {
        Set<String> used = new TreeSet<>();
        files(LAYOUTS, ".ui").forEach(layout -> all(KIT_NAME, read(layout)).forEach(name -> used.add(name.group(1))));
        files(SOURCES, ".java")
                .forEach(source -> all(KIT_IN_JAVA, read(source))
                        .forEach(call -> all(STRING, call.group(1)).forEach(name -> used.add(name.group(1)))));

        assertThat(used).contains("Ink", "MenuOnStyle", "HealthWarnStyle");
        assertThat(kits())
                .isNotEmpty()
                .allSatisfy(kit -> assertThat(definitions(read(kit)).keySet())
                        .as(kit.toString())
                        .containsAll(used));
    }

    @Test
    void everyTextColourSaysWhatItIsReadOn() {
        for (Path kit : kits()) {
            Set<String> used = new TreeSet<>();
            Stream.concat(files(LAYOUTS, ".ui").stream(), Stream.of(kit))
                    .forEach(file -> all(TEXT_COLOUR, read(file)).forEach(name -> used.add(name.group(1))));

            assertThat(used).isNotEmpty();
            assertThat(all(READ_ON, read(kit)).stream().map(name -> name.group(1)))
                    .as(kit.toString())
                    .containsAll(used);
        }
    }

    @Test
    void aPictureHasTheFillItsKitSays() throws IOException {
        int pictures = 0;
        for (Path kit : kits()) {
            for (MatchResult picture : all(PICTURE, read(kit))) {
                Look look = new Look(kit.getParent().getFileName().toString());
                byte[] painted = LookFiles.load(look).get(look.layout(picture.group(2) + "@2x.png"));
                java.awt.image.BufferedImage image =
                        javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(painted));
                int middle = image.getRGB(image.getWidth() / 2, image.getHeight() / 2);

                assertThat("#%06X".formatted(middle & 0xffffff))
                        .as("%s in %s", picture.group(1), kit)
                        .isEqualTo(picture.group(3));
                pictures++;
            }
        }

        assertThat(pictures).isGreaterThanOrEqualTo(30);
    }

    @Test
    void textIsReadable() {
        List<String> hardToRead = new ArrayList<>();
        for (Path kit : kits()) {
            Map<String, String> names = definitions(read(kit));
            for (MatchResult text : all(READ_ON, read(kit))) {
                for (String surface : text.group(3).split(",\\s*")) {
                    if (surface.strip().equals("HytaleWindow")) {
                        continue; // Hytale's own sprite: its colour is not in our files
                    }
                    assertThat(names).containsKey(surface.strip());
                    double contrast = contrast(text.group(2), surface(surface.strip(), kit, names));
                    if (contrast < 4.5) {
                        hardToRead.add("%s: %s on %s"
                                .formatted(kit.getParent().getFileName(), text.group(1), surface.strip()));
                    }
                }
            }
        }

        assertThat(hardToRead).containsExactlyInAnyOrderElementsOf(HARD_TO_READ_TODAY);
    }

    private static String surface(String name, Path kit, Map<String, String> names) {
        return all(PICTURE, read(kit)).stream()
                .filter(picture -> picture.group(1).equals(name))
                .map(picture -> picture.group(3))
                .findFirst()
                .orElse(names.get(name));
    }

    private static String resolve(String layout, Map<String, String> kit) {
        Map<String, String> own = definitions(layout);
        String body = expand(DEFINITION.matcher(layout).replaceAll(""), own);
        return KIT_NAME.matcher(body)
                .replaceAll(name -> java.util.regex.Matcher.quoteReplacement(expand("@" + name.group(1), kit)));
    }

    private static String expand(String text, Map<String, String> names) {
        String before = text;
        for (int depth = 0; depth < 10; depth++) {
            String after = OWN_NAME.matcher(before)
                    .replaceAll(name ->
                            java.util.regex.Matcher.quoteReplacement(names.getOrDefault(name.group(1), name.group())));
            if (after.equals(before)) {
                return after;
            }
            before = after;
        }
        throw new IllegalStateException("Names that refer to each other: " + text);
    }

    private static Map<String, String> definitions(String file) {
        Map<String, String> names = new LinkedHashMap<>();
        all(DEFINITION, file).forEach(name -> names.put(name.group(1), name.group(2)));
        return names;
    }

    private static double contrast(String one, String other) {
        double first = luminance(one);
        double second = luminance(other);
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }

    private static double luminance(String colour) {
        int rgb = Integer.parseInt(colour.substring(1), 16);
        return 0.2126 * channel(rgb >> 16) + 0.7152 * channel(rgb >> 8) + 0.0722 * channel(rgb);
    }

    private static double channel(int value) {
        double part = (value & 0xff) / 255.0;
        return part <= 0.04045 ? part / 12.92 : Math.pow((part + 0.055) / 1.055, 2.4);
    }

    private static List<Path> kits() {
        return files(LOOKS, "Kit.ui");
    }

    private static List<MatchResult> all(Pattern pattern, String text) {
        return pattern.matcher(text).results().toList();
    }

    private static List<Path> files(Path folder, String ending) {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(file -> file.toString().endsWith(ending)).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
