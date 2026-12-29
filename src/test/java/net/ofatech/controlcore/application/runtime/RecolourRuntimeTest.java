package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.RecolourApi;
import net.ofatech.controlcore.domain.ports.game.RecolourPictures.Job;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RecolourRuntimeTest extends RuntimeTestBase {

    private static final String CABLE = "mymod:cable-colour";

    private RecolourApi recolour;

    @BeforeEach
    void setUp() {
        runtime.setup();
        recolour = ControlCoreApi.get().recolour();
    }

    private static String code(Result<Void> result) {
        return result.isSuccess() ? "" : result.error().code();
    }

    @Test
    void whatModsRegisterIsPaintedAtStartInTheDeclaredDefaults() {
        assertThat(code(recolour.colour(CABLE, 0x123456))).isEmpty();
        assertThat(code(recolour.colour("mymod:trim", 0xabcdef))).isEmpty();
        assertThat(code(recolour.register("Items/T.png", "Items/S.png", "Items/M.png", CABLE, "mymod:trim")))
                .isEmpty();
        assertThat(platform.recolourPictures.painted).isEmpty();

        runtime.start();

        assertThat(platform.recolourPictures.painted)
                .containsExactly(
                        new Job("Items/T.png", "Items/S.png", "Items/M.png", List.of(0x123456, 0xabcdef), "mymod"));
    }

    @Test
    void theServerOwnersChoiceIsPaintedInsteadOfTheDefault() {
        recolour.colour(CABLE, 0x123456);
        recolour.register("T.png", "S.png", null, CABLE);
        var setting = service(net.ofatech.controlcore.application.settings.SettingsRegistry.class);
        var id = new net.ofatech.controlcore.domain.model.settings.SettingId("mymod", "cable-colour");

        assertThat(setting.write(id, java.util.Optional.empty(), "gold").isSuccess())
                .isTrue();
        assertThat(setting.write(id, java.util.Optional.empty(), "mauve").isSuccess())
                .isFalse();
        runtime.start();

        assertThat(platform.recolourPictures.painted.getFirst().colours()).containsExactly(0xE0B43C);
    }

    @Test
    void theListHasSixteenColoursAndTheCableDefaults() {
        recolour.colour(CABLE, 0x123456);
        var type = service(net.ofatech.controlcore.application.settings.SettingsRegistry.class)
                .definition(new net.ofatech.controlcore.domain.model.settings.SettingId("mymod", "cable-colour"))
                .orElseThrow()
                .type();

        assertThat(((net.ofatech.controlcore.domain.model.settings.SettingType.ChoiceType) type).options())
                .hasSize(17)
                .startsWith("default");
        assertThat(java.util.List.copyOf(net.ofatech.controlcore.domain.model.Palette.COLOURS.values()))
                .contains(0xB0713A, 0xE0B43C, 0x9AA0A8, 0xC8552D, 0x7A2E24)
                .isSortedAccordingTo(java.util.Comparator.comparingInt(
                        (Integer rgb) -> -(299 * (rgb >> 16) + 587 * (rgb >> 8 & 0xFF) + 114 * (rgb & 0xFF))));
    }

    @Test
    void badNamesAndSecondClaimsAreRefused() {
        recolour.colour(CABLE, 0x123456);
        assertThat(code(recolour.colour("cable", 1))).isEqualTo("Recolour.BadName");
        assertThat(code(recolour.colour("mymod:Cable", 1))).isEqualTo("Recolour.BadName");
        assertThat(code(recolour.colour(CABLE, 1))).isEqualTo("Recolour.Taken");

        for (String file : List.of("", "/T.png", "../T.png", "a/../T.png", "a\\T.png", "T.jpg")) {
            assertThat(code(recolour.register(file, "S.png", null, CABLE)))
                    .as(file)
                    .isEqualTo("Recolour.BadFile");
            assertThat(code(recolour.register("T.png", file, null, CABLE)))
                    .as(file)
                    .isEqualTo("Recolour.BadFile");
            assertThat(code(recolour.register("T.png", "S.png", file, CABLE)))
                    .as(file)
                    .isEqualTo("Recolour.BadFile");
        }
        assertThat(code(recolour.register("T.png", "S.png", null))).isEqualTo("Recolour.BadColours");
        assertThat(code(recolour.register("T.png", "S.png", null, CABLE, CABLE)))
                .isEqualTo("Recolour.BadColours");
        assertThat(code(recolour.register("T.png", "S.png", "M.png", CABLE, CABLE, CABLE, CABLE)))
                .isEqualTo("Recolour.BadColours");
        assertThat(code(recolour.register("T.png", "S.png", null, "mymod:other")))
                .isEqualTo("Recolour.UnknownColour");
        assertThat(code(recolour.register("T.png", "S.png", null, CABLE))).isEmpty();
        assertThat(code(recolour.register("T.png", "S.png", null, CABLE))).isEqualTo("Recolour.Taken");
        assertThat(platform.log.lines).anyMatch(line -> line.contains("mymod") && line.contains("T.png"));
    }

    @Test
    void theFiveHundredAndThirteenthTargetIsRefused() {
        recolour.colour(CABLE, 0x123456);
        for (int i = 0; i < 512; i++) {
            assertThat(code(recolour.register("T" + i + ".png", "S.png", null, CABLE)))
                    .isEmpty();
        }

        assertThat(code(recolour.register("Last.png", "S.png", null, CABLE))).isEqualTo("Recolour.TooMany");
    }

    @Test
    void nothingIsAddedOnceThePicturesArePainted() {
        recolour.colour(CABLE, 0x123456);
        runtime.start();

        assertThat(code(recolour.colour("mymod:late", 1))).isEqualTo("Recolour.TooLate");
        assertThat(code(recolour.register("T.png", "S.png", null, CABLE))).isEqualTo("Recolour.TooLate");
    }
}
