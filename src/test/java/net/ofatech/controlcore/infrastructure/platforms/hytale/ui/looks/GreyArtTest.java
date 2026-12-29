package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** The looks ship grey art. What reaches the game must be, pixel for pixel, the coloured art it replaced. */
class GreyArtTest {

    private static final Path LOOKS = Path.of("src/main/resources/looks");
    private static final Path BEFORE = Path.of("src/test/resources/looks/sprite-pixels.txt");

    @Test
    void everyPictureReachesTheGameAsItLookedBefore() throws IOException, NoSuchAlgorithmException {
        Map<String, String> before = new TreeMap<>();
        for (String line : Files.readAllLines(BEFORE, UTF_8)) {
            String[] parts = line.split(" ");
            before.put(parts[0], parts[1]);
        }
        Map<String, String> now = new TreeMap<>();
        for (Path folder : looks()) {
            Look look = new Look(folder.getFileName().toString());
            for (Map.Entry<String, byte[]> file : LookFiles.load(look).entrySet()) {
                if (file.getKey().endsWith(".png")) {
                    String name = file.getKey().substring(file.getKey().lastIndexOf('/') + 1);
                    now.put(look.folder() + "/" + name, digest(file.getValue()));
                }
            }
        }

        assertThat(before).hasSize(34);
        assertThat(now).isEqualTo(before);
    }

    @Test
    void everyShippedPictureIsPureGreyAndReachesWhite() throws IOException {
        int pictures = 0;
        for (Path folder : looks()) {
            try (Stream<Path> files = Files.list(folder)) {
                for (Path file :
                        files.filter(f -> f.toString().endsWith(".png")).toList()) {
                    BufferedImage image = ImageIO.read(file.toFile());
                    int brightest = 0;
                    for (int pixel :
                            image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth())) {
                        int red = pixel >> 16 & 0xff;
                        assertThat(List.of(pixel >> 8 & 0xff, pixel & 0xff))
                                .as(file.toString())
                                .containsOnly(red);
                        if (pixel >>> 24 != 0) {
                            brightest = Math.max(brightest, red);
                        }
                    }
                    assertThat(brightest).as(file.toString()).isEqualTo(255);
                    pictures++;
                }
            }
        }

        assertThat(pictures).isEqualTo(34);
    }

    private static List<Path> looks() throws IOException {
        try (Stream<Path> folders = Files.list(LOOKS)) {
            return folders.filter(folder -> Files.exists(folder.resolve("Kit.ui")))
                    .toList();
        }
    }

    private static String digest(byte[] png) throws IOException, NoSuchAlgorithmException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        ByteBuffer bytes = ByteBuffer.allocate(8 + image.getWidth() * image.getHeight() * 4)
                .putInt(image.getWidth())
                .putInt(image.getHeight());
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                bytes.putInt(argb << 8 | argb >>> 24);
            }
        }
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.array()));
    }
}
