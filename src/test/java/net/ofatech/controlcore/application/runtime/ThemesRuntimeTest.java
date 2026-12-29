package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.ThemesApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.event.ThemeChosen;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.MenuColors;
import net.ofatech.controlcore.domain.model.hub.Theme;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ThemesRuntimeTest extends RuntimeTestBase {

    private static final String MOD = "vampires";
    private static final String SAVED = "setting:controlcore:theme";
    private static final String KIT = "@Ink = #ffffff;\n@Panel = #000000;\n";

    private PlayerInfo ana;
    private ThemesApi themes;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
        themes = ControlCoreApi.get().themes();
    }

    private void set(String id, String value) {
        platform.commands.run("cc-pref", ana, Map.of("id", "controlcore:" + id, "value", value));
    }

    @Test
    void withoutOwnColoursThePlayerHasTheColoursOfTheirLookAndNothingIsSent() {
        platform.connectedPublisher.publish(new PlayerJoined(ana));

        assertThat(themes.colors(ana.id())).isEqualTo(new MenuColors("#000000", "#ffffff", "#ffffff", "#000000"));
        assertThat(platform.looks.tints).isEmpty();
    }

    @Test
    void turningOwnColoursOnStartsFromTheLookAndSendsEveryBuiltInLookOnce() {
        List<ThemeChosen> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(ThemeChosen.class, heard::add);

        set("own-colors", "true");

        assertThat(platform.looks.tints).hasSize(1);
        assertThat(platform.looks.tints.getFirst())
                .containsOnlyKeys("slate", "grimoire", "blood-moon", "azure")
                .allSatisfy((look, palette) -> assertThat(palette).containsEntry("Panel", "#1c1c1c"));
        assertThat(heard).hasSize(1);
    }

    @Test
    void aPickedColourIsSentAndReadByMods() {
        set("own-colors", "true");

        set("color-panel", "#202060");

        assertThat(platform.looks.tints.getLast().get("azure")).containsEntry("Panel", "#202060");
        assertThat(themes.colors(ana.id()).panel()).isEqualTo("#202060");
    }

    @Test
    void aColourThePlayerPickedBeforeIsNotReplacedByTheLooks() {
        set("color-panel", "#202060");

        set("own-colors", "true");

        assertThat(themes.colors(ana.id()).panel()).isEqualTo("#202060");
    }

    @Test
    void aPickedColourSendsNothingWhileOwnColoursAreOff() {
        set("color-panel", "#202060");

        assertThat(platform.looks.tints).isEmpty();
    }

    @Test
    void turningOwnColoursOffSendsTheSharedKitsBack() {
        set("own-colors", "true");
        set("color-panel", "#202060");

        set("own-colors", "false");

        assertThat(platform.looks.tints.getLast())
                .allSatisfy((look, palette) -> assertThat(palette).isEmpty());
        assertThat(themes.colors(ana.id()).panel()).isEqualTo("#000000");
    }

    @Test
    void theColoursAreSentAgainOnEveryJoin() {
        set("own-colors", "true");
        platform.looks.tints.clear();

        platform.connectedPublisher.publish(new PlayerJoined(ana));
        platform.connectedPublisher.publish(new PlayerJoined(ana));

        assertThat(platform.looks.tints).hasSize(2);
    }

    @Test
    void anotherModsLookKeepsItsOwnColours() {
        themes.register(MOD, Theme.of("night", Text.of("Night"), "@Ink = #eeeeee;\n@Panel = #111111;\n", Map.of()));
        set("own-colors", "true");
        set("color-panel", "#202060");

        themes.choose(ana.id(), "night");

        assertThat(platform.looks.tints.getLast()).doesNotContainKey("night");
        assertThat(themes.colors(ana.id()).panel()).isEqualTo("#111111");
    }

    @Test
    void fourLooksAreBuiltInAndSlateIsTheDefault() {
        assertThat(themes.all()).extracting(Theme::id).containsExactly("slate", "grimoire", "blood-moon", "azure");
        assertThat(themes.serverDefault().id()).isEqualTo("slate");
        assertThat(themes.of(ana.id()).id()).isEqualTo("slate");
    }

    @Test
    void theChoiceIsAPlayerPreferenceSoTheCommandChangesIt() {
        platform.commands.run("cc-pref", ana, Map.of("id", "controlcore:theme", "value", "grimoire"));

        assertThat(themes.of(ana.id()).id()).isEqualTo("grimoire");
    }

    @Test
    void choosingThroughTheApiSavesTheSamePreferenceAndTellsMods() {
        List<ThemeChosen> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(ThemeChosen.class, heard::add);

        assertThat(themes.choose(ana.id(), "blood-moon").isSuccess()).isTrue();

        assertThat(platform.playerData.get(ana.id(), SAVED)).contains("blood-moon");
        assertThat(heard).containsExactly(new ThemeChosen(ana.id(), "blood-moon"));
    }

    @Test
    void aLookThatDoesNotExistCannotBeChosen() {
        assertThat(themes.choose(ana.id(), "nope").isFailure()).isTrue();
        assertThat(themes.setServerDefault("nope").isFailure()).isTrue();
        assertThat(themes.of(ana.id()).id()).isEqualTo("slate");
    }

    @Test
    void theServerDefaultIsForPlayersWhoDidNotChoose() {
        PlayerInfo ben = platform.players.join("Ben");
        themes.choose(ben.id(), "azure");

        assertThat(themes.setServerDefault("grimoire").isSuccess()).isTrue();

        assertThat(themes.serverDefault().id()).isEqualTo("grimoire");
        assertThat(themes.of(ana.id()).id()).isEqualTo("grimoire");
        assertThat(themes.of(ben.id()).id()).isEqualTo("azure");
    }

    @Test
    void aModsLookCanBeChosenAndEarlierChoicesStay() {
        themes.choose(ana.id(), "azure");

        assertThat(themes.register(MOD, crypt()).isSuccess()).isTrue();

        assertThat(platform.looks.added).extracting(Theme::id).contains("crypt");
        assertThat(themes.of(ana.id()).id()).isEqualTo("azure");
        assertThat(themes.choose(ana.id(), "crypt").isSuccess()).isTrue();
        assertThat(themes.of(ana.id()).id()).isEqualTo("crypt");
    }

    @Test
    void aSavedLookThatIsMissingShowsTheServerDefaultAndIsKept() {
        platform.playerData.put(ana.id(), SAVED, "crypt");
        themes.setServerDefault("grimoire");
        assertThat(themes.of(ana.id()).id()).isEqualTo("grimoire");
        assertThat(platform.playerData.get(ana.id(), SAVED)).contains("crypt");

        themes.register(MOD, crypt());

        assertThat(themes.of(ana.id()).id()).isEqualTo("crypt");
    }

    @Test
    void anUnregisteredLookIsGoneAndItsPlayersGetTheDefault() {
        themes.register(MOD, crypt());
        themes.choose(ana.id(), "crypt");

        themes.unregister("crypt");

        assertThat(themes.all()).extracting(Theme::id).doesNotContain("crypt");
        assertThat(themes.of(ana.id()).id()).isEqualTo("slate");
    }

    @Test
    void aBuiltInLookCannotBeReplacedOrRemoved() {
        Result<Void> replaced = themes.register(MOD, Theme.of("slate", Text.of("Mine"), KIT, Map.of()));
        themes.unregister("slate");

        assertThat(replaced.error().code()).isEqualTo("Themes.Taken");
        assertThat(themes.all()).extracting(Theme::id).contains("slate");
    }

    @Test
    void idsThatDifferOnlyInDashesAreTheSameLookAndTheModThatComesFirstByIdWinsInAnyOrder() {
        themes.register("wolves", Theme.of("look2", Text.of("Second"), KIT, Map.of()));
        Result<Void> second = themes.register(MOD, Theme.of("look-2", Text.of("First"), KIT, Map.of()));

        assertThat(second.isSuccess()).isTrue();
        assertThat(themes.all()).extracting(Theme::id).contains("look-2").doesNotContain("look2");
        assertThat(ControlCoreApi.get().clashes().list()).singleElement().satisfies(clash -> {
            assertThat(clash.tableId()).isEqualTo("controlcore:looks");
            assertThat(clash.winner().modId()).isEqualTo(MOD);
            assertThat(clash.losers()).extracting(loser -> loser.modId()).containsExactly("wolves");
        });
    }

    @Test
    void twoModsWithTheSameLookIdBothStayTheFirstByModIdWinsWhicheverLoadsFirstAndTheClashIsListed() {
        assertThat(themes.register("wolves", named("Wolf crypt")).isSuccess()).isTrue();
        assertThat(themes.register(MOD, named("Vampire crypt")).isSuccess()).isTrue();

        assertThat(themes.all())
                .filteredOn(look -> look.id().equals("crypt"))
                .singleElement()
                .extracting(look -> look.name().fallback())
                .isEqualTo("Vampire crypt");
        assertThat(platform.looks.added.getLast().name().fallback()).isEqualTo("Vampire crypt");
        assertThat(ControlCoreApi.get().clashes().list()).singleElement().satisfies(clash -> {
            assertThat(clash.entryId()).isEqualTo("crypt");
            assertThat(clash.winner().modId()).isEqualTo(MOD);
            assertThat(clash.losers()).extracting(loser -> loser.modId()).containsExactly("wolves");
        });
    }

    @Test
    void whenTheWinningLookIsRemovedTheOtherModsLookTakesOverAndTheClashIsGone() {
        themes.register("wolves", named("Wolf crypt"));
        themes.register(MOD, named("Vampire crypt"));

        themes.unregister("crypt");

        assertThat(themes.all())
                .filteredOn(look -> look.id().equals("crypt"))
                .singleElement()
                .extracting(look -> look.name().fallback())
                .isEqualTo("Wolf crypt");
        assertThat(platform.looks.added.getLast().name().fallback()).isEqualTo("Wolf crypt");
        assertThat(ControlCoreApi.get().clashes().list()).isEmpty();
    }

    @Test
    void afterTheServerHasStartedTheWinningLookGoesAndTheOtherModsLookIsNotSentToPlayersUntilTheNextStart() {
        themes.register("wolves", named("Wolf crypt"));
        themes.register(MOD, named("Vampire crypt"));
        themes.choose(ana.id(), "crypt");
        platform.connectedPublisher.publish(new ServerStarted());
        int sent = platform.looks.added.size();

        themes.unregister("crypt");

        assertThat(themes.all()).extracting(Theme::id).doesNotContain("crypt");
        assertThat(themes.of(ana.id()).id()).isEqualTo("slate");
        assertThat(platform.looks.added).hasSize(sent);
        assertThat(ControlCoreApi.get().clashes().list()).isEmpty();
    }

    @Test
    void aModThatRegistersItsOwnLookAgainReplacesItWithoutAClash() {
        themes.register(MOD, named("Vampire crypt"));

        assertThat(themes.register(MOD, named("Vampire crypt, new")).isSuccess())
                .isTrue();

        assertThat(themes.all())
                .filteredOn(look -> look.id().equals("crypt"))
                .singleElement()
                .extracting(look -> look.name().fallback())
                .isEqualTo("Vampire crypt, new");
        assertThat(ControlCoreApi.get().clashes().list()).isEmpty();
    }

    @Test
    void aLookThatIsRefusedForItsKitTakesNoPartInAClash() {
        themes.register(MOD, named("Vampire crypt"));

        Result<Void> refused =
                themes.register("wolves", Theme.of("crypt", Text.of("Broken"), "@Ink = #ffffff;\n", Map.of()));

        assertThat(refused.error().code()).isEqualTo("Themes.IncompleteKit");
        assertThat(ControlCoreApi.get().clashes().list()).isEmpty();
    }

    private static Theme named(String name) {
        return Theme.of("crypt", Text.of(name), KIT, Map.of());
    }

    @Test
    void aLookIsRefusedOnceTheServerHasStarted() {
        platform.connectedPublisher.publish(new ServerStarted());

        Result<Void> late = themes.register(MOD, crypt());

        assertThat(late.error().code()).isEqualTo("Themes.TooLate");
        assertThat(platform.looks.added).extracting(Theme::id).doesNotContain("crypt");
    }

    @Test
    void aKitThatLacksANameIsRefusedWithThatName() {
        Result<Void> refused = themes.register(MOD, Theme.of("crypt", Text.of("Crypt"), "@Ink = #ffffff;\n", Map.of()));

        assertThat(refused.error().code()).isEqualTo("Themes.IncompleteKit");
        assertThat(refused.error().description()).contains("Panel").doesNotContain("Ink");
    }

    @Test
    void aKitThatNamesAPictureItDoesNotBringIsRefusedWithEveryMissingName() {
        String kit = KIT + """
                @Box = PatchStyle(TexturePath: "panel.png", Border: 9);
                @Edge = PatchStyle(TexturePath: "edge.png", Border: 9);
                @List = (DefaultArrowTexturePath: "caret.png", Mark: "deep/mark.png");
                """;

        Result<Void> refused =
                themes.register(MOD, Theme.of("crypt", Text.of("Crypt"), kit, Map.of("panel@2x.png", new byte[] {1})));

        assertThat(refused.error().code()).isEqualTo("Themes.MissingPictures");
        assertThat(refused.error().description())
                .contains("caret.png, deep/mark.png, edge.png")
                .doesNotContain("panel.png");
        assertThat(platform.looks.added).extracting(Theme::id).doesNotContain("crypt");
        assertThat(themes.all()).extracting(Theme::id).doesNotContain("crypt");
    }

    @Test
    void aKitMayNameHytalesOwnPicturesPlainPicturesAndOnesInComments() {
        String kit = KIT + """
                @Frame = PatchStyle(TexturePath: "../../../../Common/CheckBoxFrame.png", Border: 7);
                @Box = PatchStyle(TexturePath: "panel.png", Border: 9); // was "old.png"
                """;

        assertThat(themes.register(MOD, Theme.of("crypt", Text.of("Crypt"), kit, Map.of("panel.png", new byte[] {1})))
                        .isSuccess())
                .isTrue();
    }

    @Test
    void commandsLeadOutOfALookThatCannotBeRead() {
        themes.register(MOD, crypt());
        themes.setServerDefault("crypt");
        themes.choose(ana.id(), "crypt");

        platform.commands.run("cc-pref", ana, Map.of("id", "controlcore:theme", "value", "slate"));
        platform.commands.runAsConsole("cc-set", Map.of("id", "controlcore:default-theme", "value", "slate"));

        assertThat(themes.of(ana.id()).id()).isEqualTo("slate");
        assertThat(themes.serverDefault().id()).isEqualTo("slate");
    }

    @Test
    void aSpriteStaysInsideItsLook() {
        for (String name : List.of("../panel.png", "a/panel.png", "a\\panel.png", "panel.ui", "")) {
            assertThatThrownBy(() -> Theme.of("crypt", Text.of("Crypt"), KIT, Map.of(name, new byte[1])))
                    .as(name)
                    .isInstanceOf(DomainException.class);
        }
    }

    private static Theme crypt() {
        return Theme.of("crypt", Text.of("Crypt"), KIT, Map.of("panel@2x.png", new byte[] {1}));
    }
}
