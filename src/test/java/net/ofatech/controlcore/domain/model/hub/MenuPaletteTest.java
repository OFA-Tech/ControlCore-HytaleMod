package net.ofatech.controlcore.domain.model.hub;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class MenuPaletteTest {

    /** Black, white, the grey where neither black nor white text is comfortable, and strong hues. */
    private static final List<String> GRID =
            List.of("#000000", "#ffffff", "#767676", "#ff0000", "#00ff00", "#0000ff", "#ffff00", "#7a3e5c", "#1d0b13");

    private static final Pattern TEXT = Pattern.compile("(?m)^@(\\w+) = (#[0-9a-fA-F]{6});[ \\t]*// on: ([\\w, ]+)$");
    private static final Pattern FLAT = Pattern.compile("(?m)^@(\\w+) = (#[0-9a-fA-F]{6});");
    private static final Pattern PICTURE = Pattern.compile("(?m)^@(\\w+) = PatchStyle\\(.*// fill: (#[0-9A-F]{6})$");

    /** Fixed badge colours that Slate already had; the player's choice never reaches them. */
    private static final List<String> BADGES_AS_TODAY = List.of("BadgeInk BadgeOp", "BadgeNoneInk BadgeNone");

    @Test
    void everyTextReadsOnEverySurfaceForEveryChoice() throws IOException {
        List<String> faults = new ArrayList<>();
        int pairs = 0;
        for (String kit : kits()) {
            Map<String, String> base = new HashMap<>();
            Stream.concat(all(PICTURE, kit).stream(), all(FLAT, kit).stream())
                    .forEach(found -> base.putIfAbsent(found.group(1), found.group(2)));
            for (String panel : GRID) {
                for (String accent : GRID) {
                    for (String text : GRID) {
                        Map<String, String> own = MenuPalette.of(kit, panel, accent, text);
                        for (MatchResult line : all(TEXT, kit)) {
                            String ink = own.getOrDefault(line.group(1), line.group(2));
                            for (String surface : line.group(3).split(",\\s*")) {
                                if (surface.equals("HytaleWindow")
                                        || BADGES_AS_TODAY.contains(line.group(1) + " " + surface)) {
                                    continue;
                                }
                                String behind = own.getOrDefault(surface, base.get(surface));
                                assertThat(behind).as(surface).isNotNull();
                                pairs++;
                                if (contrast(ink, behind) < 4.5) {
                                    faults.add("%s %s on %s %s (panel %s, accent %s, text %s)"
                                            .formatted(line.group(1), ink, surface, behind, panel, accent, text));
                                }
                            }
                        }
                    }
                }
            }
        }

        assertThat(pairs).isGreaterThan(100_000);
        assertThat(faults).isEmpty();
    }

    @Test
    void theChoiceIsKeptWhereItAlreadyReads() throws IOException {
        Map<String, String> own = MenuPalette.of(kit("BloodMoon"), "#102030", "#ffd36b", "#f0f0f0");

        assertThat(own)
                .containsEntry("Panel", "#102030")
                .containsEntry("Title", "#ffd36b")
                .containsEntry("Ink", "#f0f0f0")
                .containsEntry("PrimaryNormal", "#ffd36b")
                .containsEntry("PrimaryInk", "#000000");
    }

    @Test
    void warningsAndBadgesKeepTheirColour() throws IOException {
        Map<String, String> own = MenuPalette.of(kit("BloodMoon"), "#102030", "#00ff00", "#f0f0f0");

        assertThat(own).doesNotContainKeys("BadgeBad", "BadgeGood", "BarError", "BarWarning", "BadgeInk", "Avatar0");
        assertThat(own).containsEntry("CardRed", "#e88a72");
    }

    private static List<String> kits() throws IOException {
        List<String> kits = new ArrayList<>();
        for (String look : List.of("Slate", "Grimoire", "BloodMoon", "Azure")) {
            kits.add(kit(look));
        }
        return kits;
    }

    private static String kit(String look) throws IOException {
        return Files.readString(Path.of("src/main/resources/looks", look, "Kit.ui"))
                .replace("\r\n", "\n");
    }

    private static List<MatchResult> all(Pattern pattern, String text) {
        return pattern.matcher(text).results().toList();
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
}
