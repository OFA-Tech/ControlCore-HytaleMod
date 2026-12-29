package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/** A look's kit in one player's colours, and the grey pictures it names. */
final class OwnKit {

    private static final Pattern PICTURE =
            Pattern.compile("(?m)^@(\\w+) = PatchStyle\\(TexturePath: \"([\\w-]+)\\.png\", Border: (\\d+)\\);");

    private OwnKit() {}

    static String of(String kit, Map<String, String> palette) {
        String own = PICTURE.matcher(kit).replaceAll(found -> {
            String fill = palette.get(found.group(1));
            if (fill == null) {
                return Matcher.quoteReplacement(found.group());
            }
            OwnArt.Tint tint = OwnArt.tint(fill);
            return "@%s = PatchStyle(TexturePath: \"own/%s%s.png\", Border: %s, Color: %s);"
                    .formatted(found.group(1), found.group(2), tint.lit() ? "_lit" : "", found.group(3), tint.color());
        });
        for (Map.Entry<String, String> colour : palette.entrySet()) {
            own = own.replaceAll("(?m)^(@" + colour.getKey() + " = )#[0-9a-fA-F]{6};", "$1" + colour.getValue() + ";");
        }
        String caret = "#ffffff".equals(palette.get("ButtonInk")) ? "light" : "dark";
        return own.replace(
                        "TexturePath: \"check.png\"", "TexturePath: \"own/check.png\", Color: " + palette.get("Accent"))
                .replace("\"caret.png\"", "\"own/caret_" + caret + ".png\"");
    }

    /** The pictures own kits of a look may name, by path beside the kit. Slate has none. */
    static Map<String, byte[]> art(Look look, String kit) {
        Map<String, byte[]> art = new HashMap<>();
        PICTURE.matcher(kit).results().forEach(found -> {
            byte[] grey = read(look, found.group(2));
            art.put("own/" + found.group(2) + "@2x.png", OwnArt.grey(grey, false));
            art.put("own/" + found.group(2) + "_lit@2x.png", OwnArt.grey(grey, true));
        });
        if (!art.isEmpty()) {
            art.put("own/check@2x.png", flat(read(look, "check"), 0xffffff));
            art.put("own/caret_light@2x.png", flat(read(look, "caret"), 0xffffff));
            art.put("own/caret_dark@2x.png", flat(read(look, "caret"), 0));
        }
        return art;
    }

    private static byte[] flat(byte[] picture, int colour) {
        try {
            BufferedImage source = ImageIO.read(new ByteArrayInputStream(picture));
            BufferedImage made = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < source.getHeight(); y++) {
                for (int x = 0; x < source.getWidth(); x++) {
                    made.setRGB(x, y, source.getRGB(x, y) & 0xff000000 | colour);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(made, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not make a picture for own colours", e);
        }
    }

    private static byte[] read(Look look, String sprite) {
        String resource = "/looks/" + look.folder() + "/" + sprite + "@2x.png";
        try (InputStream in = OwnKit.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing from the ControlCore jar: " + resource);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + resource, e);
        }
    }
}
