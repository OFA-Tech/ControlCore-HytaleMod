package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.PlayerDataApi;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.api.SavesApi;
import net.ofatech.controlcore.application.guide.GuideService;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A mod may not use the id "controlcore": the values and files under it are ControlCore's own. */
class OwnIdRuntimeTest extends RuntimeTestBase {

    private static final SaveFormat V1 = SaveFormat.version(1);
    private static final SaveFormat V2 =
            SaveFormat.version(2).upgrade(0, old -> "[1]").upgrade(1, old -> old);
    private static final String OLD = "{\"saveVersion\":1,\"data\":{}}";

    @TempDir
    Path folder;

    private PlayerInfo ana;
    private PlayerDataApi data;
    private SavesApi saves;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
        data = ControlCoreApi.get().playerData();
        saves = ControlCoreApi.get().saves();
    }

    @ParameterizedTest
    @ValueSource(strings = {"controlcore", " controlcore ", "\tcontrolcore\n"})
    void everyPublicEntranceRefusesTheOwnIdWithTheReason(String id) {
        PlayerId player = ana.id();
        Path file = folder.resolve("any.json");

        List<Runnable> entrances = List.of(
                () -> data.get(player, id, "favourites"),
                () -> data.put(player, id, "favourites", "x"),
                () -> data.remove(player, id, "favourites"),
                () -> data.keys(player, id),
                () -> saves.player(player, id, "favourites", V1),
                () -> saves.file(id, file, V1),
                () -> saves.actingFor(player).player(player, id, "favourites", V1),
                () -> saves.actingFor(player).file(id, file, V1));

        for (int i = 0; i < entrances.size(); i++) {
            int which = i;
            assertThatThrownBy(() -> entrances.get(which).run())
                    .as("entrance " + which + " with \"" + id.strip() + "\"")
                    .isInstanceOf(DomainException.class)
                    .hasMessageContaining("controlcore")
                    .hasMessageContaining("ControlCore's own");
        }
        assertThat(Files.exists(file)).isFalse();
    }

    @Test
    void erasingTheOwnIdKeepsDoingNothingAndWarning() {
        platform.playerData.put(ana.id(), "mod:controlcore:favourites", "[]");

        data.removeAll(" controlcore ", ana.id());

        assertThat(platform.playerData.get(ana.id(), "mod:controlcore:favourites"))
                .contains("[]");
        assertThat(platform.log.lines)
                .filteredOn(line -> line.startsWith("WARN") && line.contains("removeAll"))
                .hasSize(1);
    }

    @Test
    void anotherIdIsNotAffectedAndNeitherIsADifferentCase() {
        data.put(ana.id(), "acme", "homes", "1");
        data.put(ana.id(), "ControlCore", "homes", "2");

        assertThat(data.get(ana.id(), "acme", "homes")).contains("1");
        assertThat(data.keys(ana.id(), "acme")).containsExactly("homes");
        assertThat(data.get(ana.id(), "ControlCore", "homes")).contains("2");
        assertThat(saves.player(ana.id(), "acme", "homes", V1).read()).isNotNull();
        assertThatCode(() -> saves.file("acme", folder.resolve("a.json"), V1)).doesNotThrowAnyException();
    }

    @Test
    void controlCoresOwnSavesStillReadAndWriteThroughTheServiceAndTheGuide() {
        SavesService own = service(SavesService.class);
        PlayerId player = ana.id();

        assertThat(own.player(player, "controlcore", "favourites", V1)
                        .write("{\"a\":1}")
                        .isSuccess())
                .isTrue();
        assertThat(own.player(player, "controlcore", "favourites", V1).read()).contains("{\"a\":1}");
        assertThat(platform.playerData.get(player, "mod:controlcore:favourites"))
                .isPresent();

        GuideService guide = service(GuideService.class);
        guide.register(
                "acme",
                GuideChapter.of(
                        "acme:moons",
                        Text.of("Night sky"),
                        List.of(GuideEntry.of("acme:full", Text.of("Full moon"), List.of()))));
        assertThat(guide.unlock(player, "acme:seen").isSuccess()).isTrue();
        assertThat(guide.unlocked(player)).contains("acme:seen");
    }

    @Test
    void controlCoresOwnCopiesCannotBeDeletedByAModButCanByAnAdminActingForThemselves() throws IOException {
        SavesService own = service(SavesService.class);
        PlayerId player = ana.id();
        platform.playerData.put(player, "mod:controlcore:oldsave", OLD);
        own.player(player, "controlcore", "oldsave", V2).read();
        Files.writeString(folder.resolve("owned.json"), OLD);
        own.file("controlcore", folder.resolve("owned.json"), V2).read();
        platform.playerData.put(player, "mod:helixcore:other", OLD);
        saves.player(player, "helixcore", "other", V2).read();
        assertThat(saves.copies()).hasSize(3);
        String theirs = saves.copies().stream()
                .filter(copy -> copy.modId().equals("helixcore"))
                .findFirst()
                .orElseThrow()
                .id();

        for (var copy : saves.copies()) {
            if (copy.modId().equals("controlcore")) {
                assertThat(saves.deleteCopy(copy.id()).error().code()).isEqualTo("Saves.Own");
            }
        }
        assertThat(saves.copies()).as("nothing of ControlCore's was deleted").hasSize(3);
        assertThat(saves.deleteCopy(theirs).isSuccess())
                .as("another mod's copy still goes")
                .isTrue();

        SavesApi admin = saves.actingFor(ana.id());
        String own1 = admin.copies().stream()
                .filter(copy -> copy.modId().equals("controlcore"))
                .findFirst()
                .orElseThrow()
                .id();
        assertThat(admin.deleteCopy(own1).isSuccess()).isTrue();
    }

    @Test
    void anIdIsOnlyOneWordSoOtherModNamesStillWork() {
        assertThatCode(() -> data.put(ana.id(), "controlcore2", "k", "v")).doesNotThrowAnyException();
        assertThatCode(() -> data.put(ana.id(), "mycontrolcore", "k", "v")).doesNotThrowAnyException();
        assertThat(data.get(ana.id(), "controlcore2", "k")).contains("v");
    }
}
