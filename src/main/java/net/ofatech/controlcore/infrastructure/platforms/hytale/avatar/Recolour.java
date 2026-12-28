package net.ofatech.controlcore.infrastructure.platforms.hytale.avatar;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Optional;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;

/** Grey and silhouette pictures. The caller has already refused pictures larger than were asked for. */
public final class Recolour {

    private static final int SHADOW = 0x1A1A1A;

    private Recolour() {}

    /** Empty when it cannot be done: the coloured picture would show what the look is there to hide. */
    public static Optional<byte[]> apply(byte[] png, AvatarRequest.Look look) {
        if (look == AvatarRequest.Look.NORMAL) {
            return Optional.of(png);
        }
        try {
            BufferedImage source = ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(png)));
            if (source == null) {
                return Optional.empty();
            }
            BufferedImage made = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < source.getHeight(); y++) {
                for (int x = 0; x < source.getWidth(); x++) {
                    int argb = source.getRGB(x, y);
                    int colour = SHADOW;
                    if (look == AvatarRequest.Look.GREY) {
                        int light = (299 * (argb >> 16 & 0xFF) + 587 * (argb >> 8 & 0xFF) + 114 * (argb & 0xFF)) / 1000;
                        colour = light * 0x010101;
                    }
                    made.setRGB(x, y, argb >>> 24 == 0 ? 0 : argb & 0xFF000000 | colour);
                }
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (var out = new MemoryCacheImageOutputStream(bytes)) {
                ImageIO.write(made, "png", out);
            }
            return Optional.of(bytes.toByteArray());
        } catch (java.io.IOException | RuntimeException | LinkageError e) {
            return Optional.empty();
        }
    }
}
