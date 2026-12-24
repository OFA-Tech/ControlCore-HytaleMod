package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class LookFilesTest {

    private static final Path PACK = Path.of("src/main/resources/Common/UI/Custom/Pages/ControlCore");
    private static final Path LAYOUTS = Path.of("src/main/resources/looks/layouts");
    private static final Path SOURCES = Path.of("src/main/java");
    private static final Pattern LAYOUT_PATH = Pattern.compile("\"Pages/ControlCore/[^\"]*\\.ui\"");

    @Test
    void everyLayoutIsWrittenIntoTheLookWithPathsThatStillResolve() {
        Map<String, byte[]> files = LookFiles.of(
                "Slate",
                "@Ink = #e9e4d6;",
                Map.of("Row.ui", "$C = \"../../Common.ui\";\nGroup { Background: \"Icons/Restart.png\"; }"),
                Map.of());

        assertThat(files)
                .containsOnlyKeys("Pages/ControlCore/Looks/Slate/Kit.ui", "Pages/ControlCore/Looks/Slate/Row.ui");
        assertThat(new String(files.get("Pages/ControlCore/Looks/Slate/Row.ui"), UTF_8))
                .contains("$C = \"../../../../Common.ui\"")
                .contains("\"../../Icons/Restart.png\"");
    }

    @Test
    void theKitBesideALayoutKeepsItsPath() {
        Map<String, byte[]> files = LookFiles.of("Slate", "", Map.of("Row.ui", "$K = \"Kit.ui\";"), Map.of());

        assertThat(new String(files.get("Pages/ControlCore/Looks/Slate/Row.ui"), UTF_8))
                .isEqualTo("$K = \"Kit.ui\";");
    }

    @Test
    void spritesAreCopiedUnchangedIntoTheLook() {
        byte[] sprite = {1, 2, 3};

        assertThat(LookFiles.of("Slate", "", Map.of(), Map.of("panel@2x.png", sprite)))
                .containsEntry("Pages/ControlCore/Looks/Slate/panel@2x.png", sprite);
    }

    @Test
    void slateHoldsEveryLayoutInTheFolder() throws IOException {
        List<String> expected = Stream.concat(
                        names(LAYOUTS).stream().map(Look.SLATE::layout), Stream.of(Look.SLATE.kit()))
                .toList();

        assertThat(expected).hasSizeGreaterThan(30);
        assertThat(LookFiles.load(Look.SLATE)).containsOnlyKeys(expected);
    }

    @Test
    void noLayoutIsLeftInTheAssetPack() throws IOException {
        assertThat(names(PACK)).isEmpty();
    }

    @Test
    void javaNamesNoLayoutPathOutsideLook() throws IOException {
        try (Stream<Path> sources = Files.walk(SOURCES)) {
            assertThat(sources.filter(file -> file.toString().endsWith(".java"))
                            .filter(file -> LAYOUT_PATH.matcher(read(file)).find())
                            .map(file -> file.getFileName().toString()))
                    .isEmpty();
        }
    }

    private static List<String> names(Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".ui"))
                    .toList();
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
