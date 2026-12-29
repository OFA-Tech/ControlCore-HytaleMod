package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Function;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/** Writes the shared layouts into a look, two folders deeper than the paths inside them expect. */
final class LookFiles {

    private static final List<String> LAYOUTS = List.of(
            "AnnouncementRow.ui",
            "BackupRow.ui",
            "ControlPanel.ui",
            "HealthRow.ui",
            "HistoryRow.ui",
            "HubButton.ui",
            "HubButtons.ui",
            "HubCard.ui",
            "HubDropdown.ui",
            "HubEmpty.ui",
            "HubFact.ui",
            "HubField.ui",
            "HubGrid.ui",
            "Home.ui",
            "HomeLine.ui",
            "HomeOpen.ui",
            "HomeProgress.ui",
            "HomeSquare.ui",
            "HomeSquares.ui",
            "HomeTracked.ui",
            "HomeWaiting.ui",
            "HubHeading.ui",
            "HubPerson.ui",
            "HubProgress.ui",
            "HubSlider.ui",
            "HubText.ui",
            "HubToggle.ui",
            "KeyCapture.ui",
            "KeyProbe.ui",
            "MenuEntry.ui",
            "ModDepRow.ui",
            "ModRow.ui",
            "Overlay.ui",
            "OverlayToast.ui",
            "OverlayWarning.ui",
            "PermissionRow.ui",
            "PlayerDetailHeading.ui",
            "PlayerDetailLine.ui",
            "PlayerFact.ui",
            "PlayerProfile.ui",
            "PlayerRow.ui",
            "ProfileRow.ui",
            "RuleActionRow.ui",
            "RuleRow.ui",
            "SettingCategory.ui",
            "SettingChoiceRow.ui",
            "SettingColorRow.ui",
            "SettingDecimalRow.ui",
            "SettingInfoRow.ui",
            "SettingIntegerRow.ui",
            "SettingKeyRow.ui",
            "SettingListItem.ui",
            "SettingListRow.ui",
            "SettingTextColorRow.ui",
            "SettingTextRow.ui",
            "SettingToggleRow.ui",
            "SnapshotRow.ui",
            "TrackedBox.ui");
    private static final Pattern OUTSIDE_THE_LOOK = Pattern.compile("\"(?!Kit\\.ui\")([^\"\\n]+\\.(?:ui|png))\"");

    private static final Pattern TEXTURE = Pattern.compile("TexturePath: \"([\\w-]+)\\.png\"");

    private LookFiles() {}

    static Map<String, byte[]> load(Look look) {
        String kit = kit(look);
        return of(look.folder(), kit, layouts(look), sprites(look, kit));
    }

    /** The shared layouts, each replaced by the look's own file of that name where it has one. */
    static Map<String, String> layouts(Look look) {
        return layouts(look, LookFiles::find);
    }

    static Map<String, String> layouts(Look look, Function<String, Optional<String>> find) {
        Map<String, String> layouts = new HashMap<>();
        for (String name : LAYOUTS) {
            layouts.put(
                    name,
                    find.apply("/looks/" + look.folder() + "/layouts/" + name)
                            .orElseGet(() -> text("/looks/layouts/" + name)));
        }
        return layouts;
    }

    static String kit(Look look) {
        return text("/looks/" + look.folder() + "/Kit.ui");
    }

    /**
     * The pictures a kit names, painted from the look's grey art; Hytale finds {@code panel@2x.png} when a kit says
     * {@code panel.png}.
     */
    static Map<String, byte[]> sprites(Look look, String kit) {
        Map<String, byte[]> sprites = new HashMap<>();
        Properties colours = colours(look);
        TEXTURE.matcher(kit)
                .results()
                .map(name -> name.group(1) + "@2x.png")
                .forEach(name -> sprites.computeIfAbsent(
                        name,
                        file -> paint(read("/looks/" + look.folder() + "/" + file), colours.getProperty(file, ""))));
        return sprites;
    }

    /** A look without pictures of its own, such as Slate, has no table. */
    private static Properties colours(Look look) {
        Properties colours = new Properties();
        find("/looks/" + look.folder() + "/colours.properties").ifPresent(table -> {
            try {
                colours.load(new StringReader(table));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        return colours;
    }

    /** Gives each grey of the picture the colour the table names for its level and alpha. */
    static byte[] paint(byte[] grey, String table) {
        Map<Integer, Integer> colours = new HashMap<>();
        for (String entry : table.split(" ")) {
            if (!entry.isEmpty()) {
                String[] parts = entry.split(":");
                colours.put(Integer.parseInt(parts[0], 16), Integer.parseInt(parts[1], 16));
            }
        }
        try {
            BufferedImage source = ImageIO.read(new ByteArrayInputStream(grey));
            BufferedImage painted =
                    new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < source.getHeight(); y++) {
                for (int x = 0; x < source.getWidth(); x++) {
                    int argb = source.getRGB(x, y);
                    int level = argb & 0xff;
                    int alpha = argb >>> 24;
                    Integer colour = colours.get(level << 8 | alpha);
                    if (colour == null) {
                        throw new IllegalStateException("No colour for grey " + level + " with alpha " + alpha);
                    }
                    painted.setRGB(x, y, alpha << 24 | colour);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(painted, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not paint a picture of a look", e);
        }
    }

    static Map<String, byte[]> of(String folder, String kit, Map<String, String> layouts, Map<String, byte[]> sprites) {
        Look look = new Look(folder);
        Map<String, byte[]> files = new HashMap<>();
        files.put(look.kit(), kit.getBytes(StandardCharsets.UTF_8));
        layouts.forEach((name, layout) -> files.put(
                look.layout(name),
                OUTSIDE_THE_LOOK.matcher(layout).replaceAll("\"../../$1\"").getBytes(StandardCharsets.UTF_8)));
        sprites.forEach((name, sprite) -> files.put(look.layout(name), sprite));
        return files;
    }

    private static Optional<String> find(String resource) {
        return LookFiles.class.getResource(resource) == null ? Optional.empty() : Optional.of(text(resource));
    }

    private static String text(String resource) {
        return new String(read(resource), StandardCharsets.UTF_8);
    }

    private static byte[] read(String resource) {
        try (InputStream in = LookFiles.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing from the ControlCore jar: " + resource);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + resource, e);
        }
    }
}
