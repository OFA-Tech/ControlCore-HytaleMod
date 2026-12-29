package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import net.ofatech.controlcore.domain.model.hub.MenuPalette;

/**
 * The grey art a player's own colours are tinted onto. A tint only darkens, so each picture of a look comes twice:
 * "shaded" (white middle, darker frame) for light fills and "lit" (grey middle, white frame) for dark ones,
 * whose darker frame would disappear.
 */
final class OwnArt {

    private static final int LIT_MIDDLE = MenuPalette.LIT_LIMIT;
    private static final int FLAT = 8;
    private static final int SHADED_FRAME = 64;

    /** Which of the two pictures to use, and the {@code Color} to give it. */
    record Tint(boolean lit, String color) {}

    private OwnArt() {}

    static Tint tint(String fill) {
        int rgb = Integer.parseInt(fill.substring(1), 16);
        int red = rgb >> 16;
        int green = rgb >> 8 & 0xff;
        int blue = rgb & 0xff;
        if (Math.max(red, Math.max(green, blue)) > LIT_MIDDLE) {
            return new Tint(false, fill);
        }
        return new Tint(true, "#%02x%02x%02x".formatted(full(red), full(green), full(blue)));
    }
    /** One of the two pictures, made from a look's grey art: what differs most from the middle stays the frame. */
    static byte[] grey(byte[] art, boolean lit) {
        try {
            BufferedImage source = ImageIO.read(new ByteArrayInputStream(art));
            int width = source.getWidth();
            int height = source.getHeight();
            int[] pixels = source.getRGB(0, 0, width, height, null, 0, width);
            int middle = pixels[height / 2 * width + width / 2] & 0xff;
            int furthest = 1;
            for (int pixel : pixels) {
                if (pixel >>> 24 != 0) {
                    furthest = Math.max(furthest, Math.abs((pixel & 0xff) - middle));
                }
            }
            for (int i = 0; i < pixels.length; i++) {
                int apart = Math.min(furthest, Math.abs((pixels[i] & 0xff) - middle));
                // A faint frame goes at least half way. A lit one is flat white: dark fills have no room for shades.
                int level = lit
                        ? apart > FLAT ? 255 : LIT_MIDDLE
                        : apart > FLAT ? 255 - (255 - SHADED_FRAME) * (furthest + apart) / (2 * furthest) : 255;
                pixels[i] = pixels[i] & 0xff000000 | level * 0x010101;
            }
            BufferedImage made = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            made.setRGB(0, 0, width, height, pixels, 0, width);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(made, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not make a grey picture for own colours", e);
        }
    }

    private static int full(int channel) {
        return Math.min(255, Math.round(channel * 255f / LIT_MIDDLE));
    }
}
