package net.ofatech.controlcore.domain.model.hub;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * A look's colours after a player chose a panel, accent and text colour. The choice is a wish: every text reaches
 * 4.5:1 on what it is written on. Badges, bars and player head places keep the look's colours.
 */
public final class MenuPalette {

    private static final double FLOOR = 4.5;
    /** Luminance of CIE L* 10: on a darker fill no frame can be seen. */
    private static final double DARKEST = 0.0113;

    private static final String BLACK = "#000000";
    private static final String WHITE = "#ffffff";

    private static final Pattern TEXT =
            Pattern.compile("(?m)^@(\\w+) = (#[0-9a-fA-F]{6});[ \\t]*// on: ([\\w, ]+?)\\s*$");

    private MenuPalette() {}

    /** The names of {@code kit} that change, each with its {@code #rrggbb}; a picture's name stands for its fill. */
    public static Map<String, String> of(String kit, String panel, String accent, String text) {
        // Black or white: one of them reads on any panel.
        String ink = stronger(panel);
        String away = ink.equals(WHITE) ? BLACK : WHITE;
        Map<String, String> own = new HashMap<>();
        own.put("Panel", panel);
        own.put("Body", mix(panel, away, 0.10));
        own.put("Inset", mix(panel, away, 0.25));
        own.put("Well", mix(panel, away, 0.40));
        own.put("Tab", mix(panel, away, 0.15));
        own.put("Toast", mix(panel, away, 0.10));
        own.put("Banner", readableUnder(mix(panel, accent, 0.15), ink, away));
        own.put("Hover", readableUnder(mix(panel, accent, 0.15), ink, away));
        own.put("Chosen", readableUnder(mix(panel, accent, 0.30), ink, away));
        own.put("BadgeRolledBack", own.get("Chosen"));
        // Warnings keep their hue and only darken or lighten.
        for (String warning : List.of("WarnBanner", "Warning")) {
            definition(kit, warning).ifPresent(colour -> own.put(warning, readableUnder(colour, ink, away)));
        }
        own.put("Edge", mix(panel, ink, 0.35));
        own.put("Line", mix(panel, ink, 0.20));
        own.put("HeadingLine", accent);
        own.put("BannerMark", accent);

        String button = mix(panel, ink, 0.15);
        String label = stronger(visible(button));
        String behind = label.equals(WHITE) ? BLACK : WHITE;
        own.put("ButtonNormal", button);
        own.put("ButtonHover", mix(button, behind, 0.15));
        own.put("ButtonPressed", mix(button, behind, 0.30));
        own.put("ButtonDisabled", own.get("Body"));
        own.put("ButtonInk", label);
        own.put("PrimaryNormal", accent);
        own.put("PrimaryHover", mix(accent, WHITE, 0.15));
        own.put("PrimaryPressed", mix(accent, BLACK, 0.20));
        own.replaceAll((name, colour) -> name.equals("ButtonInk") ? colour : visible(colour));
        own.put("PrimaryInk", stronger(own.get("PrimaryNormal")));
        own.put("PrimaryHoverInk", stronger(own.get("PrimaryHover")));
        own.put("PrimaryPressedInk", stronger(own.get("PrimaryPressed")));

        String soft = mix(text, panel, 0.15);
        String muted = mix(text, panel, 0.35);
        for (MatchResult line : TEXT.matcher(kit).results().toList()) {
            String name = line.group(1);
            String wish = switch (name) {
                case "Title", "Accent", "HeadingInk" -> accent;
                case "Ink", "DetailInk", "WarningInk", "ListInk", "FieldInk", "EntryInk" -> text;
                case "Soft" -> soft;
                case "Muted", "Faint", "FieldHintInk", "ButtonOffInk" -> muted;
                case "Warn", "ProblemInk", "BannedInk", "CardRed", "CardGold", "CardGreen", "CardBlue", "CardViolet" ->
                    line.group(2);
                default -> null;
            };
            if (wish != null) {
                List<String> surfaces = List.of(line.group(3).split(",\\s*")).stream()
                        .filter(own::containsKey)
                        .toList();
                own.put(name, towards(wish, ink, surfaces.stream().map(own::get).toList()));
            }
        }
        return own;
    }

    private static String visible(String colour) {
        String raised = colour;
        for (int step = 1; step <= 20 && luminance(raised) < DARKEST; step++) {
            raised = mix(colour, WHITE, step / 100.0);
        }
        return raised;
    }

    private static java.util.Optional<String> definition(String kit, String name) {
        return Pattern.compile("(?m)^@" + name + " = (?:(#[0-9a-fA-F]{6});|PatchStyle\\(.*// fill: (#[0-9A-F]{6}))")
                .matcher(kit)
                .results()
                .map(found -> found.group(1) != null ? found.group(1) : found.group(2))
                .findFirst();
    }

    private static String stronger(String surface) {
        return contrast(WHITE, surface) >= contrast(BLACK, surface) ? WHITE : BLACK;
    }

    /** The surface, moved away from the ink until the ink reads on it. */
    private static String readableUnder(String surface, String ink, String away) {
        for (int step = 0; step < 20; step++) {
            String moved = mix(surface, away, step / 20.0);
            if (contrast(ink, moved) >= FLOOR) {
                return moved;
            }
        }
        return away;
    }

    /** The wish, or the first step from it towards the ink that reads on every surface. */
    private static String towards(String wish, String ink, List<String> surfaces) {
        for (int step = 0; step < 20; step++) {
            String moved = mix(wish, ink, step / 20.0);
            if (surfaces.stream().allMatch(surface -> contrast(moved, surface) >= FLOOR)) {
                return moved;
            }
        }
        return ink;
    }

    private static String mix(String from, String to, double part) {
        int a = Integer.parseInt(from.substring(1), 16);
        int b = Integer.parseInt(to.substring(1), 16);
        int mixed = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int one = a >> shift & 0xff;
            mixed |= (int) Math.round(one + ((b >> shift & 0xff) - one) * part) << shift;
        }
        return "#%06x".formatted(mixed);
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
