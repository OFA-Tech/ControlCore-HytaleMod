package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class LookFilesTest {

    private static final Path PACK = Path.of("src/main/resources/Common/UI/Custom/Pages/ControlCore");
    private static final Path LAYOUTS = Path.of("src/main/resources/looks/layouts");
    private static final Path SOURCES = Path.of("src/main/java");
    private static final Pattern LAYOUT_PATH = Pattern.compile("\"Pages/ControlCore/[^\"]*\\.ui\"");

    private static final Pattern ELEMENT = Pattern.compile("#(\\w+)\\s*\\{");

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
    void aLooksOwnFileReplacesTheSharedOneForThatLookOnly() {
        Map<String, String> own = Map.of("/looks/Azure/layouts/MenuEntry.ui", "own");
        Function<String, Optional<String>> find = resource -> Optional.ofNullable(own.get(resource));

        assertThat(LookFiles.layouts(new Look("Azure"), find))
                .containsEntry("MenuEntry.ui", "own")
                .hasSameSizeAs(LookFiles.layouts(Look.SLATE));
        assertThat(LookFiles.layouts(Look.SLATE, find)).isEqualTo(LookFiles.layouts(Look.SLATE));
    }

    @Test
    void aReplacementHasASharedNameAndEveryIdOfTheSharedFile() throws IOException {
        List<String> faults = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/looks"))) {
            files.filter(file -> file.toString().endsWith(".ui"))
                    .filter(file -> file.getParent().endsWith("layouts")
                            && !file.getParent().equals(LAYOUTS))
                    .forEach(file -> {
                        Path shared = LAYOUTS.resolve(file.getFileName());
                        if (!Files.exists(shared)) {
                            faults.add(file + " replaces nothing");
                            return;
                        }
                        missingIds(read(shared), read(file)).forEach(id -> faults.add(file + " lacks #" + id));
                    });
        }

        assertThat(faults).isEmpty();
    }

    @Test
    void aMissingIdIsNamed() {
        assertThat(missingIds("Group #Rows {\n  Label #Title {}\n}", "Group #Rows {}"))
                .containsExactly("Title");
    }

    private static List<String> missingIds(String shared, String own) {
        Set<String> kept = ids(own);
        return ids(shared).stream().filter(id -> !kept.contains(id)).toList();
    }

    private static Set<String> ids(String layout) {
        return ELEMENT.matcher(layout).results().map(found -> found.group(1)).collect(Collectors.toSet());
    }

    /** The client reads a key up to the first other character and then lets nobody into a world. */
    @Test
    void noTextKeyThatIsSentHoldsAnythingButLettersDigitsAndDots() throws IOException {
        List<String> faults = new ArrayList<>();
        List<Path> looks;
        try (Stream<Path> folders = Files.list(Path.of("src/main/resources/looks"))) {
            looks = folders.filter(folder -> Files.exists(folder.resolve("Kit.ui")))
                    .toList();
        }
        for (Path look : looks) {
            LookFiles.load(new Look(look.getFileName().toString())).forEach((name, bytes) -> {
                if (name.endsWith(".ui")) {
                    badKeys(new String(bytes, UTF_8)).forEach(key -> faults.add(name + ": " + key));
                }
            });
        }

        assertThat(looks).hasSizeGreaterThan(3);
        assertThat(faults).isEmpty();
    }

    @Test
    void aBadTextKeyIsNamed() {
        assertThat(badKeys("Text: %a.b1; @Text = %a.b_c; // %x_y\nText: \"5%_\"; Text: %a-b;"))
                .containsExactly("%a.b_c", "%a-b");
    }

    private static List<String> badKeys(String layout) {
        String code = layout.replaceAll("\"[^\"\\n]*\"|//[^\\n]*", "");
        return Pattern.compile("%[A-Za-z][^\\s;,(){}]*")
                .matcher(code)
                .results()
                .map(java.util.regex.MatchResult::group)
                .filter(key -> !key.matches("%[A-Za-z0-9.]+"))
                .toList();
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
