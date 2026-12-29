package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Theme;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HytaleLooksTest {

    private static final PlayerId ANA = new PlayerId(UUID.randomUUID());

    private final List<Map<String, byte[]>> sent = new ArrayList<>();
    private final HytaleLooks looks = new HytaleLooks(sent::add);

    @Test
    void anIdBecomesAFolder() {
        assertThat(Look.of("slate")).isEqualTo(Look.SLATE);
        assertThat(Look.of("blood-moon").folder()).isEqualTo("BloodMoon");
    }

    @Test
    void everyKitMustDefineWhatSlateDefines() {
        assertThat(looks.kitNames()).contains("Ink", "Panel", "MenuOnStyle", "CardViolet");
    }

    @ParameterizedTest
    @ValueSource(strings = {"grimoire", "blood-moon", "azure"})
    void aBuiltInLookComesWithItsPictures(String id) {
        Theme theme = looks.load(id, Text.of(id));

        assertThat(theme.sprites()).containsKeys("panel@2x.png", "inset@2x.png");
        for (String name : looks.kitNames()) {
            assertThat(theme.kit()).contains("@" + name + " = ");
        }
    }

    @Test
    void anAddedLookIsSentWithItsKitItsPicturesAndEveryLayout() {
        looks.add(Theme.of("crypt", Text.of("Crypt"), "@Ink = #ffffff;", Map.of("panel@2x.png", new byte[] {1})));

        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst())
                .containsKeys(
                        "Pages/ControlCore/Looks/Crypt/Kit.ui",
                        "Pages/ControlCore/Looks/Crypt/panel@2x.png",
                        "Pages/ControlCore/Looks/Crypt/ControlPanel.ui",
                        "Pages/ControlCore/Looks/Crypt/OverlayToast.ui");
    }

    @Test
    void aPlayersLookIsAskedEachTime() {
        assertThat(looks.of(ANA)).isEqualTo(Look.SLATE);
        String[] chosen = {"azure"};
        looks.follow(player -> chosen[0]);

        assertThat(looks.of(ANA).folder()).isEqualTo("Azure");
        chosen[0] = "grimoire";
        assertThat(looks.of(ANA).folder()).isEqualTo("Grimoire");
    }

    @Test
    void theOldNameOfAzureAppearsNowhere() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main"))) {
            assertThat(files.filter(Files::isRegularFile).filter(HytaleLooksTest::hasOldName))
                    .isEmpty();
        }
    }

    private static boolean hasOldName(Path file) {
        try {
            String text = new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.ISO_8859_1);
            return (file + text).toLowerCase(Locale.ROOT).contains("tensura");
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void aBuiltInLookShipsTheGreyPicturesOwnColoursName() {
        looks.add(looks.load("blood-moon", net.ofatech.controlcore.domain.model.text.Text.of("Blood Moon")));

        org.assertj.core.api.Assertions.assertThat(sent.getLast())
                .containsKeys(
                        "Pages/ControlCore/Looks/BloodMoon/own/panel@2x.png",
                        "Pages/ControlCore/Looks/BloodMoon/own/panel_lit@2x.png");
    }
}
