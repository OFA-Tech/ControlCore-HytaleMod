package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import net.ofatech.controlcore.domain.model.hub.MenuPalette;
import org.junit.jupiter.api.Test;

class OwnArtTest {

    private static final List<String> LOOKS = List.of("Grimoire", "BloodMoon", "Azure");

    /** Near-black, hued near-black, the two sides of the rule's limit, mid grey, white and strong hues. */
    private static final List<String> GRID = List.of(
            "#000000", "#050505", "#000018", "#000091", "#909090", "#919191", "#1d0b13", "#000081", "#606060",
            "#616161", "#767676", "#808080", "#818181", "#ffffff", "#ff0000", "#00ff00", "#0000ff", "#ffff00",
            "#7a3e5c");

    private static final Pattern PICTURE =
            Pattern.compile("(?m)^@(\\w+) = PatchStyle\\(TexturePath: \"([\\w-]+)\\.png\".*// fill: (#[0-9A-F]{6})$");
    private static final Pattern TEXT = Pattern.compile("(?m)^@(\\w+) = (#[0-9a-fA-F]{6});[ \\t]*// on: ([\\w, ]+)$");

    @Test
    void theOwnSetHasAWhiteOrDarkMiddleAndTheFrameOnTheOtherSideOfIt() throws IOException {
        for (String look : LOOKS) {
            for (MatchResult picture : pictures(kit(look))) {
                BufferedImage source = read(grey(look, picture.group(2)));
                BufferedImage shaded = read(OwnArt.grey(grey(look, picture.group(2)), false));
                BufferedImage lit = read(OwnArt.grey(grey(look, picture.group(2)), true));
                assertThat(level(shaded, shaded.getWidth() / 2, shaded.getHeight() / 2))
                        .isEqualTo(255);
                assertThat(level(lit, lit.getWidth() / 2, lit.getHeight() / 2)).isEqualTo(144);
                for (int y = 0; y < source.getHeight(); y++) {
                    for (int x = 0; x < source.getWidth(); x++) {
                        int alpha = source.getRGB(x, y) >>> 24;
                        assertThat(shaded.getRGB(x, y) >>> 24).isEqualTo(alpha);
                        assertThat(lit.getRGB(x, y) >>> 24).isEqualTo(alpha);
                        if (alpha != 0) {
                            assertThat(level(lit, x, y)).isGreaterThanOrEqualTo(144);
                        }
                    }
                }
            }
        }
    }

    @Test
    void everyChoiceGivesItsFillAVisibleEdgeAndReadableText() throws IOException {
        List<String> faults = new ArrayList<>();
        for (String look : LOOKS) {
            String kit = kit(look);
            List<MatchResult> pictures = pictures(kit);
            List<BufferedImage> shaded = new ArrayList<>();
            List<BufferedImage> lit = new ArrayList<>();
            for (MatchResult picture : pictures) {
                shaded.add(read(OwnArt.grey(grey(look, picture.group(2)), false)));
                lit.add(read(OwnArt.grey(grey(look, picture.group(2)), true)));
            }
            for (String panel : GRID) {
                for (String accent : GRID) {
                    Map<String, String> own = MenuPalette.of(kit, panel, accent, "#808080");
                    for (int i = 0; i < pictures.size(); i++) {
                        String name = pictures.get(i).group(1);
                        String wanted = own.get(name);
                        OwnArt.Tint tint = OwnArt.tint(wanted);
                        BufferedImage art = (tint.lit() ? lit : shaded).get(i);
                        String fill = seen(art, art.getWidth() / 2, art.getHeight() / 2, tint.color());
                        String where = "%s %s %s (panel %s, accent %s)".formatted(look, name, fill, panel, accent);
                        if (distance(fill, wanted) > 1) {
                            faults.add(where + " is not " + wanted);
                        }
                        double edge = 0;
                        for (int step = 0; step < art.getHeight() / 2; step++) {
                            edge = Math.max(edge, apart(art, art.getWidth() / 2, step, tint.color(), fill));
                        }
                        double side = 0;
                        for (int step = 0; step < art.getWidth() / 2; step++) {
                            side = Math.max(side, apart(art, step, art.getHeight() / 2, tint.color(), fill));
                        }
                        if (Math.min(edge, side) < 10) {
                            faults.add(where + " has an edge of only " + Math.min(edge, side));
                        }
                        for (MatchResult text : TEXT.matcher(kit).results().toList()) {
                            if (List.of(text.group(3).split(",\\s*")).contains(name)
                                    && contrast(own.getOrDefault(text.group(1), text.group(2)), fill) < 4.5) {
                                faults.add(where + " hides " + text.group(1));
                            }
                        }
                    }
                }
            }
        }
        assertThat(faults).isEmpty();
    }

    @Test
    void theThreeStatesOfAButtonKeepOneFrameAndHoverShows() throws IOException {
        String kit = kit("BloodMoon");
        List<String> accents = new ArrayList<>(GRID);
        for (int grey = 0; grey < 256; grey++) {
            accents.add("#%02x%02x%02x".formatted(grey, grey, grey));
        }
        for (int red = 0; red < 256; red += 16) {
            for (int green = 0; green < 256; green += 16) {
                for (int blue = 0; blue < 256; blue += 16) {
                    accents.add("#%02x%02x%02x".formatted(red, green, blue));
                }
            }
        }
        List<String> faults = new ArrayList<>();
        for (String accent : accents) {
            // The accent doubles as the panel, so ordinary buttons see the same spread.
            Map<String, String> own = MenuPalette.of(kit, accent, accent, "#808080");
            if (lightness(accent) >= 10.5) {
                assertThat(own.get("PrimaryNormal")).isEqualTo(accent);
            }
            for (String family : List.of("Button", "Primary")) {
                String normal = own.get(family + "Normal");
                for (String state : List.of("Hover", "Pressed")) {
                    String fill = own.get(family + state);
                    String where = "%s%s %s beside %s (%s)".formatted(family, state, fill, normal, accent);
                    if (OwnArt.tint(fill).lit() != OwnArt.tint(normal).lit()) {
                        faults.add(where + " flips the frame");
                    }
                    if (Math.abs(lightness(fill) - lightness(normal)) < 4) {
                        faults.add(where + " does not show");
                    }
                    String ink = family.equals("Button") ? own.get("ButtonInk") : own.get("Primary" + state + "Ink");
                    if (contrast(ink, fill) < 4.5) {
                        faults.add(where + " hides its text");
                    }
                }
            }
        }
        assertThat(faults).isEmpty();
    }

    private static String kit(String look) throws IOException {
        return Files.readString(Path.of("src/main/resources/looks", look, "Kit.ui"), UTF_8)
                .replace("\r\n", "\n");
    }

    private static byte[] grey(String look, String sprite) throws IOException {
        return Files.readAllBytes(Path.of("src/main/resources/looks", look, sprite + "@2x.png"));
    }

    private static List<MatchResult> pictures(String kit) {
        List<MatchResult> pictures = PICTURE.matcher(kit).results().toList();
        assertThat(pictures).hasSizeGreaterThanOrEqualTo(10);
        return pictures;
    }

    private static BufferedImage read(byte[] png) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(png));
    }

    private static int level(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) & 0xff;
    }

    /** What the client shows: each channel of the grey times the colour. */
    private static String seen(BufferedImage art, int x, int y, String color) {
        int level = level(art, x, y);
        int rgb = Integer.parseInt(color.substring(1), 16);
        return "#%02x%02x%02x"
                .formatted(
                        Math.round(level * (rgb >> 16) / 255f),
                        Math.round(level * (rgb >> 8 & 0xff) / 255f),
                        Math.round(level * (rgb & 0xff) / 255f));
    }

    private static double apart(BufferedImage art, int x, int y, String color, String fill) {
        return art.getRGB(x, y) >>> 24 < 255 ? 0 : Math.abs(lightness(seen(art, x, y, color)) - lightness(fill));
    }

    private static int distance(String one, String other) {
        int a = Integer.parseInt(one.substring(1), 16);
        int b = Integer.parseInt(other.substring(1), 16);
        int most = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            most = Math.max(most, Math.abs((a >> shift & 0xff) - (b >> shift & 0xff)));
        }
        return most;
    }

    /** CIE L*, 0 to 100: equal steps look about equally far apart, also among dark colours. */
    private static double lightness(String colour) {
        double y = luminance(colour);
        return y > 0.008856 ? 116 * Math.cbrt(y) - 16 : 903.3 * y;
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
