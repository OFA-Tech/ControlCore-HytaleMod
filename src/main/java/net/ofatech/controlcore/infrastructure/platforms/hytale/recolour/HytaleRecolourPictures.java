package net.ofatech.controlcore.infrastructure.platforms.hytale.recolour;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import net.ofatech.controlcore.domain.ports.game.RecolourPictures;
import net.ofatech.controlcore.domain.ports.system.Log;

/** Greys, repeats and colours pictures, and keeps what it made in a folder. */
public final class HytaleRecolourPictures implements RecolourPictures {

    /** Raise it when painting changes, so cached pictures are made again. */
    private static final int VERSION = 1;

    private static final int MAX_SIDE = 256;
    private static final int MAX_BYTES = 64 * 1024;

    private final Function<String, byte[]> read;
    private final Predicate<String> hytales;
    private final BiConsumer<String, byte[]> add;
    private final Path cache;
    private final Log log;

    /**
     * @param read the bytes of an active asset, or null
     * @param hytales whether a name is one of Hytale's own pictures
     * @param add registers a picture under a name
     */
    public HytaleRecolourPictures(
            Function<String, byte[]> read,
            Predicate<String> hytales,
            BiConsumer<String, byte[]> add,
            Path cache,
            Log log) {
        this.read = read;
        this.hytales = hytales;
        this.add = add;
        this.cache = cache;
        this.log = log;
    }

    @Override
    public void paint(List<Job> jobs) {
        for (Job job : jobs) {
            try {
                if (hytales.test(job.target())) {
                    throw new IOException(job.target() + " is one of Hytale's own pictures");
                }
                add.accept(job.target(), picture(job));
            } catch (IOException | RuntimeException | LinkageError e) {
                log.warn("Recolour: " + job.modId() + " did not get " + job.target() + ": " + e.getMessage());
            }
        }
    }

    // shortcut: pictures of old sources stay in the folder, clear it if it ever grows large.
    private byte[] picture(Job job) throws IOException {
        byte[] source = asset(job.source());
        byte[] mask = job.mask() == null ? null : asset(job.mask());
        Path file = cache.resolve(key(source, mask, job.colours()) + ".png");
        if (Files.isRegularFile(file)) {
            byte[] kept = Files.readAllBytes(file);
            if (readable(kept)) {
                return kept;
            }
        }
        byte[] made = painted(decode(source), mask == null ? null : decode(mask), job.colours());
        try {
            Files.createDirectories(cache);
            Files.write(file, made);
        } catch (IOException e) {
            log.warn("Recolour: could not keep " + job.target() + " for the next start: " + e.getMessage());
        }
        return made;
    }

    private byte[] asset(String name) throws IOException {
        byte[] bytes = read.apply(name);
        if (bytes == null) {
            throw new IOException("there is no picture " + name);
        }
        if (bytes.length > MAX_BYTES) {
            throw new IOException(name + " is larger than 64 KB");
        }
        return bytes;
    }

    private static boolean readable(byte[] png) {
        try {
            decode(png);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** The size is checked before the pixels are read, so a small file cannot ask for a huge picture. */
    private static BufferedImage decode(byte[] png) throws IOException {
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new IOException("not a picture");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                if (reader.getWidth(0) > MAX_SIDE || reader.getHeight(0) > MAX_SIDE) {
                    throw new IOException("larger than 256 x 256");
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    private static byte[] painted(BufferedImage source, BufferedImage mask, List<Integer> colours) throws IOException {
        BufferedImage size = mask == null ? source : mask;
        BufferedImage made = new BufferedImage(size.getWidth(), size.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < made.getHeight(); y++) {
            for (int x = 0; x < made.getWidth(); x++) {
                int argb = source.getRGB(x % source.getWidth(), y % source.getHeight());
                int part = 0;
                if (mask != null) {
                    // Levels 0, 128 and 255; a part without a colour takes the last one.
                    int level = light(mask.getRGB(x, y));
                    part = Math.min(level <= 64 ? 0 : level <= 191 ? 1 : 2, colours.size() - 1);
                }
                int colour = colours.get(part);
                int light = light(argb);
                made.setRGB(
                        x,
                        y,
                        argb & 0xFF000000
                                | (colour >> 16 & 0xFF) * light / 255 << 16
                                | (colour >> 8 & 0xFF) * light / 255 << 8
                                | (colour & 0xFF) * light / 255);
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var out = new MemoryCacheImageOutputStream(bytes)) {
            ImageIO.write(made, "png", out);
        }
        return bytes.toByteArray();
    }

    private static int light(int argb) {
        return (299 * (argb >> 16 & 0xFF) + 587 * (argb >> 8 & 0xFF) + 114 * (argb & 0xFF)) / 1000;
    }

    private static String key(byte[] source, byte[] mask, List<Integer> colours) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(sha(source));
            sha.update(mask == null ? new byte[32] : sha(mask));
            sha.update((VERSION + " " + colours).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] sha(byte[] bytes) throws NoSuchAlgorithmException {
        return MessageDigest.getInstance("SHA-256").digest(bytes);
    }
}
