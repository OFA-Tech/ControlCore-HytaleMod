package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;
import javax.imageio.ImageIO;
import net.ofatech.controlcore.domain.model.hub.MenuPalette;
import org.junit.jupiter.api.Test;

class OwnKitTest {

    private static final Look LOOK = Look.of("blood-moon");

    @Test
    void anOwnKitTintsEveryPictureAndLeavesNoSharedOne() {
        String shared = LookFiles.kit(LOOK);
        Map<String, String> palette = MenuPalette.of(shared, "#e0e0f0", "#203080", "#101010");

        String own = OwnKit.of(shared, palette);

        assertThat(own).doesNotContainPattern("TexturePath: \"(?!own/)[\\w-]+\\.png\"");
        assertThat(own).doesNotContain("\"caret.png\"").contains("@Panel = " + palette.get("Panel") + ";");
        assertThat(own).containsPattern("@Inset = PatchStyle\\(TexturePath: \"own/inset.png\", Border: \\d+, Color: #");
        assertThat(own).containsPattern("TexturePath: \"own/check.png\", Color: " + palette.get("Accent"));
        assertThat(own).contains("@Ink = " + palette.get("Ink") + ";");
    }

    @Test
    void everyPictureAnOwnKitNamesIsShippedWithTheLook() throws IOException {
        for (String id : new String[] {"grimoire", "blood-moon", "azure"}) {
            Look look = Look.of(id);
            Map<String, byte[]> art = OwnKit.art(look, LookFiles.kit(look));
            for (String panel : new String[] {"#f0f0f0", "#101010"}) {
                String own =
                        OwnKit.of(LookFiles.kit(look), MenuPalette.of(LookFiles.kit(look), panel, panel, "#808080"));
                java.util.regex.Pattern.compile("\"(own/[\\w-]+)\\.png\"")
                        .matcher(own)
                        .results()
                        .forEach(name -> assertThat(art).containsKey(name.group(1) + "@2x.png"));
            }
            for (byte[] png : art.values()) {
                BufferedImage picture = ImageIO.read(new ByteArrayInputStream(png));
                assertThat(picture.getWidth()).isPositive();
            }
        }
    }

    @Test
    void aLookWithoutPicturesShipsNone() {
        assertThat(OwnKit.art(Look.SLATE, LookFiles.kit(Look.SLATE))).isEmpty();
    }
}
