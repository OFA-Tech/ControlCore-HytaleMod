package net.ofatech.controlcore.infrastructure.platforms.hytale.recolour;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import javax.imageio.ImageIO;
import net.ofatech.controlcore.domain.ports.game.RecolourPictures.Job;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HytaleRecolourPicturesTest {

    private static final int RED = 0xff0000;
    private static final int GREEN = 0x00ff00;
    private static final int BLUE = 0x0000ff;

    @TempDir
    Path cache;

    private final Map<String, byte[]> assets = new HashMap<>();
    private final Map<String, byte[]> added = new HashMap<>();
    private final RecordingLog log = new RecordingLog();

    private void paint(Job... jobs) {
        new HytaleRecolourPictures(assets::get, "Hytale.png"::equals, added::put, cache, log).paint(List.of(jobs));
    }

    private static Job job(String target, String source, String mask, Integer... colours) {
        return new Job(target, source, mask, List.of(colours), "mymod");
    }

    private static byte[] png(int width, int height, BiFunction<Integer, Integer, Integer> argb) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, argb.apply(x, y));
            }
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] flat(int size, int argb) {
        return png(size, size, (x, y) -> argb);
    }

    private BufferedImage made(String target) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(added.get(target)));
    }

    private int at(String target, int x, int y) throws IOException {
        return made(target).getRGB(x, y);
    }

    @Test
    void theSourceIsGreyedByLightThenColouredAndKeepsItsAlpha() throws IOException {
        assets.put("S.png", png(2, 1, (x, y) -> x == 0 ? 0xffffffff : 0x8000ff00));

        paint(job("T.png", "S.png", null, 0x8040ff));

        assertThat(at("T.png", 0, 0)).isEqualTo(0xff8040ff);
        // Pure green is 149 of 255 light.
        assertThat(at("T.png", 1, 0)).isEqualTo(0x80 << 24 | 0x80 * 149 / 255 << 16 | 0x40 * 149 / 255 << 8 | 149);
    }

    @Test
    void theNearestMaskLevelNamesThePartAndTheSourceRepeatsOverTheMask() throws IOException {
        int[] levels = {0, 64, 65, 128, 191, 192, 255};
        assets.put("S.png", png(2, 1, (x, y) -> x == 0 ? 0xffffffff : 0xff000000));
        assets.put("M.png", png(levels.length * 2, 3, (x, y) -> 0xff000000 | levels[x / 2] * 0x010101));

        paint(job("T.png", "S.png", "M.png", RED, GREEN, BLUE));

        BufferedImage made = made("T.png");
        assertThat(made.getWidth()).isEqualTo(14);
        assertThat(made.getHeight()).isEqualTo(3);
        int[] parts = {RED, RED, GREEN, GREEN, GREEN, BLUE, BLUE};
        for (int i = 0; i < levels.length; i++) {
            assertThat(made.getRGB(i * 2, 2)).as("level %d", levels[i]).isEqualTo(0xff000000 | parts[i]);
            assertThat(made.getRGB(i * 2 + 1, 2)).isEqualTo(0xff000000);
        }
    }

    @Test
    void aLevelWithoutAColourTakesTheNearestPartThatHasOne() throws IOException {
        assets.put("S.png", flat(1, 0xffffffff));
        assets.put("M.png", flat(1, 0xffffffff));

        paint(job("T.png", "S.png", "M.png", RED, GREEN));

        assertThat(at("T.png", 0, 0)).isEqualTo(0xff000000 | GREEN);
    }

    @Test
    void aBadOrMissingPictureIsLoggedAndTheOthersArePainted() {
        assets.put("S.png", flat(1, 0xffffffff));
        assets.put("Junk.png", new byte[] {1, 2, 3});
        assets.put("Wide.png", png(257, 1, (x, y) -> 0));
        assets.put("Tall.png", png(1, 257, (x, y) -> 0));
        assets.put("Heavy.png", java.util.Arrays.copyOf(flat(1, 0), 64 * 1024 + 1));
        assets.put("Largest.png", png(256, 256, (x, y) -> 0));

        paint(
                job("a.png", "Gone.png", null, RED),
                job("b.png", "S.png", "Gone.png", RED),
                job("c.png", "Junk.png", null, RED),
                job("d.png", "Wide.png", null, RED),
                job("e.png", "Tall.png", null, RED),
                job("f.png", "Heavy.png", null, RED),
                job("g.png", "S.png", "Wide.png", RED),
                job("Hytale.png", "S.png", null, RED),
                job("ok.png", "Largest.png", null, RED));

        assertThat(added).containsOnlyKeys("ok.png");
        assertThat(log.lines).hasSize(8).allMatch(line -> line.contains("mymod"));
    }

    @Test
    void anAssetThatFailsToReadDoesNotStopTheRest() {
        assets.put("S.png", flat(1, 0xffffffff));
        new HytaleRecolourPictures(
                        name -> {
                            if (name.equals("Boom.png")) {
                                throw new IllegalStateException("boom");
                            }
                            return assets.get(name);
                        },
                        name -> false,
                        added::put,
                        cache,
                        log)
                .paint(List.of(job("a.png", "Boom.png", null, RED), job("ok.png", "S.png", null, RED)));

        assertThat(added).containsOnlyKeys("ok.png");
    }

    @Test
    void theCacheIsKeyedBySourceMaskAndColoursAndABrokenFileIsMadeAgain() throws IOException {
        assets.put("S.png", flat(1, 0xffffffff));
        assets.put("M.png", flat(1, 0xff000000));
        Job job = job("T.png", "S.png", "M.png", RED);

        paint(job);
        paint(job);
        assertThat(files()).isEqualTo(1);

        paint(job("T.png", "S.png", "M.png", GREEN));
        assertThat(files()).isEqualTo(2);
        assets.put("M.png", flat(2, 0xff000000));
        paint(job);
        assertThat(files()).isEqualTo(3);
        assets.put("S.png", flat(1, 0xff808080));
        paint(job);
        assertThat(files()).isEqualTo(4);
        assertThat(at("T.png", 0, 0)).isEqualTo(0xff800000);

        try (var cached = Files.list(cache)) {
            for (Path file : cached.toList()) {
                Files.write(file, new byte[] {1});
            }
        }
        paint(job);
        assertThat(at("T.png", 0, 0)).isEqualTo(0xff800000);
    }

    @Test
    void whatTheCacheHoldsIsUsedWithoutPaintingAgain() throws IOException {
        assets.put("S.png", flat(1, 0xffffffff));
        paint(job("T.png", "S.png", null, RED));
        byte[] stored = flat(1, 0xff123456);
        try (var cached = Files.list(cache)) {
            Files.write(cached.findFirst().orElseThrow(), stored);
        }

        paint(job("T.png", "S.png", null, RED));

        assertThat(added.get("T.png")).isEqualTo(stored);
    }

    @Test
    void aCacheThatCannotBeWrittenStillGivesThePicture() throws IOException {
        assets.put("S.png", flat(1, 0xffffffff));
        Files.delete(cache);
        Files.write(cache, new byte[] {1});

        paint(job("T.png", "S.png", null, RED));

        assertThat(added).containsOnlyKeys("T.png");
    }

    private long files() throws IOException {
        try (var cached = Files.list(cache)) {
            return cached.count();
        }
    }
}
