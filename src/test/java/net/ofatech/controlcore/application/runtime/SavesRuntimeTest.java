package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.DamagedSave;
import net.ofatech.controlcore.api.HealthApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.ProtectedSave;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveCopy;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.api.SavesApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SavesRuntimeTest extends RuntimeTestBase {

    private static final SaveFormat V1 = SaveFormat.version(1);
    private static final SaveFormat V2 =
            SaveFormat.version(2).upgrade(0, old -> "[1]").upgrade(1, old -> old);
    private static final String NEWER = "{\"saveVersion\":9,\"data\":{}}";
    private static final String DAMAGED = "{\"a\":";
    private static final String OLD = "{\"saveVersion\":1,\"data\":{}}";

    @TempDir
    Path folder;

    private PlayerInfo admin;
    private SavesApi saves;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        saves = ControlCoreApi.get().saves();
    }

    @Test
    void everyProtectedSaveIsListedWithItsModAndReason() throws IOException {
        file("newer.json", NEWER, V1);
        file("failed.json", "{}", V1);
        saves.file("helixcore", Files.createDirectory(folder.resolve("locked.json")), V1)
                .read();
        file("fine.json", OLD, V1);

        assertThat(saves.protectedSaves())
                .extracting(ProtectedSave::state)
                .containsExactlyInAnyOrder(Save.State.NEWER, Save.State.UPGRADE_FAILED, Save.State.UNREADABLE);
        assertThat(saves.protectedSaves()).allSatisfy(save -> {
            assertThat(save.modId()).isEqualTo("helixcore");
            assertThat(save.save()).endsWith(".json").doesNotContain("\\");
            assertThat(save.reason().fallbackText()).isNotBlank();
            assertThat(save.players()).isEmpty();
        });
        assertThat(saves.protectedSaves())
                .filteredOn(save -> save.state() == Save.State.NEWER)
                .singleElement()
                .satisfies(save ->
                        assertThat(save.reason().fallbackText()).contains("9").contains("1"));
    }

    @Test
    void controlCoresOwnUnreadableFilesAreListed() {
        platform.ownFileProblems.add(new OwnFiles.Problem(folder.resolve("SettingValues.json"), Optional.empty()));

        assertThat(saves.protectedSaves()).singleElement().satisfies(save -> {
            assertThat(save.modId()).isEqualTo("controlcore");
            assertThat(save.save()).endsWith("SettingValues.json");
            assertThat(save.state()).isEqualTo(Save.State.UNREADABLE);
        });
    }

    @Test
    void aSaveThatWasTakenAwayLeavesTheList() throws IOException {
        file("newer.json", NEWER, V1);

        Files.delete(folder.resolve("newer.json"));

        assertThat(saves.protectedSaves()).isEmpty();
    }

    @Test
    void manyPlayersWithTheSameSaveShareOneLineAndOneDelete() {
        for (int i = 0; i < 300; i++) {
            player("newer", NEWER);
            player("old", OLD);
        }

        assertThat(saves.protectedSaves())
                .singleElement()
                .satisfies(save -> assertThat(save.players()).hasSize(300));
        assertThat(saves.copies()).singleElement().satisfies(copy -> {
            assertThat(copy.modId()).isEqualTo("helixcore");
            assertThat(copy.save()).isEqualTo("old");
            assertThat(copy.version()).isEqualTo(1);
            assertThat(copy.players()).hasSize(300);
        });

        assertThat(saves.deleteCopy(saves.copies().getFirst().id()).isSuccess()).isTrue();

        assertThat(saves.copies()).isEmpty();
        assertThat(platform.playerData.all().values())
                .allSatisfy(values -> assertThat(values.keySet()).noneMatch(key -> key.startsWith("save-copy:")));
    }

    @Test
    void aFileCopyIsDeletedAndRecorded() throws IOException {
        file("groups.json", OLD, V2);
        SaveCopy copy = saves.copies().getFirst();
        assertThat(copy.version()).isEqualTo(1);
        assertThat(copy.save()).endsWith("groups.json");

        assertThat(run("cc-save-copy-delete", Map.of("copy", copy.id(), "confirm", "no"))
                        .error()
                        .code())
                .isEqualTo("Saves.Confirm");
        assertThat(folder.resolve("groups.json.v1")).exists();

        assertThat(reply("cc-save-copy-delete", Map.of("copy", copy.id(), "confirm", "confirm")))
                .contains(copy.id());

        assertThat(folder.resolve("groups.json.v1")).doesNotExist();
        assertThat(folder.resolve("groups.json")).exists();
        HistoryApi history = ControlCoreApi.get().history();
        var recorded = history.list(Optional.of(HistoryApi.Kind.SAVE), "", 20);
        assertThat(recorded)
                .singleElement()
                .satisfies(change -> assertThat(change.target()).isEqualTo(copy.id()));
        assertThat(history.rollback(recorded.getFirst().id()).isFailure()).isTrue();
    }

    @Test
    void onlyAListedCopyCanBeDeleted() throws IOException {
        file("groups.json", OLD, V2);
        Path other = Files.writeString(folder.resolve("other.json.v1"), "keep");

        for (String id :
                List.of("nope", other.toString(), "helixcore:" + other, folder.resolve("groups.json") + "", "")) {
            assertThat(saves.deleteCopy(id).error().code()).isEqualTo("Saves.UnknownCopy");
        }

        assertThat(other).exists();
        assertThat(folder.resolve("groups.json")).exists();
        assertThat(saves.copies()).hasSize(1);
    }

    @Test
    void playersWhoAreNotAdminsSeeAndDeleteNothing() throws IOException {
        file("newer.json", NEWER, V1);
        file("groups.json", OLD, V2);
        String id = saves.copies().getFirst().id();
        platform.deniedNodes.add("settings");
        platform.deniedNodes.add("admin");

        SavesApi theirs = saves.actingFor(admin.id());

        assertThat(theirs.protectedSaves()).isEmpty();
        assertThat(theirs.copies()).isEmpty();
        assertThat(theirs.deleteCopy(id).error().code()).isEqualTo("Saves.Forbidden");
        assertThat(run("cc-saves", Map.of()).error().code()).isEqualTo("Saves.Forbidden");
        assertThat(run("cc-save-copy-delete", Map.of("copy", id, "confirm", "confirm"))
                        .error()
                        .code())
                .isEqualTo("Saves.Forbidden");
        assertThat(folder.resolve("groups.json.v1")).exists();
    }

    @Test
    void aDamagedFileIsListedWithWhereItWentEvenAfterTheModSavedAgain() throws IOException {
        file("groups.json", DAMAGED, V1);
        saves.file("helixcore", folder.resolve("groups.json"), V1).write("{}");

        assertThat(saves.damagedSaves()).singleElement().satisfies(save -> {
            assertThat(save.modId()).isEqualTo("helixcore");
            assertThat(save.save()).endsWith("/groups.json");
            assertThat(save.keptAs()).doesNotContain("\\");
            assertThat(Path.of(save.keptAs())).hasContent(DAMAGED);
            assertThat(save.players()).isEmpty();
        });
        assertThat(saves.protectedSaves()).isEmpty();
    }

    @Test
    @SuppressWarnings("deprecation")
    void damagedPlayerSavesShareOneLineUntilThePlayersAreErased() {
        PlayerId first = player("traits", DAMAGED);
        PlayerId second = player("traits", DAMAGED);

        assertThat(saves.damagedSaves()).singleElement().satisfies(save -> {
            assertThat(save.modId()).isEqualTo("helixcore");
            assertThat(save.save()).isEqualTo("traits");
            assertThat(save.players()).containsExactlyInAnyOrder(first, second);
            assertThat(platform.playerData.get(first, save.keptAs())).contains(DAMAGED);
        });

        ControlCoreApi.get().playerData().removeAll(first);

        assertThat(saves.damagedSaves())
                .singleElement()
                .satisfies(save -> assertThat(save.players()).containsExactly(second));
    }

    @Test
    void controlCoresOwnDamagedFilesAreListedAsDamagedOnly() {
        platform.ownFileProblems.add(new OwnFiles.Problem(
                folder.resolve("players.json"), Optional.of(folder.resolve("players.json.broken-1"))));

        assertThat(saves.damagedSaves())
                .singleElement()
                .extracting(DamagedSave::modId)
                .isEqualTo("controlcore");
        assertThat(saves.protectedSaves()).isEmpty();
    }

    @Test
    void adminsSeeADamagedSaveInTheCommandTheHealthPageAndTheReport() throws IOException {
        file("groups.json", DAMAGED, V1);
        String kept = saves.damagedSaves().getFirst().keptAs();

        assertThat(reply("cc-saves", Map.of())).contains(kept).doesNotContain("Every save is being kept");
        HealthApi.Section section = ControlCoreApi.get().health().sections().stream()
                .filter(one -> one.title().equals("Saves"))
                .findFirst()
                .orElseThrow();
        assertThat(section.lines()).singleElement().satisfies(line -> {
            assertThat(line.value()).contains("groups.json").contains("groups.json.broken-");
            assertThat(line.warning()).isTrue();
        });
        reply("cc-diagnostics", Map.of());
        assertThat(platform.reports.files.values().iterator().next()).contains("groups.json.broken-");

        platform.deniedNodes.add("settings");
        platform.deniedNodes.add("admin");
        assertThat(saves.actingFor(admin.id()).damagedSaves()).isEmpty();
    }

    @Test
    void aFailedWriteIsSaidByTheCommandAndTheHealthPage() {
        platform.unsavedFiles.add(folder.resolve("players.json"));

        assertThat(reply("cc-saves", Map.of()))
                .contains("players.json could not be saved")
                .doesNotContain("Every save is being kept");
        HealthApi.Section section = ControlCoreApi.get().health().sections().stream()
                .filter(one -> one.title().equals("Saves"))
                .findFirst()
                .orElseThrow();
        assertThat(section.lines()).singleElement().satisfies(line -> {
            assertThat(line.value()).contains("players.json could not be saved");
            assertThat(line.warning()).isTrue();
        });
    }

    @Test
    void theCommandListsBothAndSaysWhenThereIsNothing() throws IOException {
        assertThat(reply("cc-saves", Map.of())).contains("Every save is being kept");

        file("newer.json", NEWER, V1);
        file("groups.json", OLD, V2);

        assertThat(reply("cc-saves", Map.of()))
                .contains("helixcore")
                .contains("newer.json")
                .contains("newer version of the mod")
                .contains(saves.copies().getFirst().id());
    }

    @Test
    void theHealthPageAndTheReportShowBothLists() throws IOException {
        file("newer.json", NEWER, V1);
        file("groups.json", OLD, V2);

        HealthApi.Section section = ControlCoreApi.get().health().sections().stream()
                .filter(one -> one.title().equals("Saves"))
                .findFirst()
                .orElseThrow();

        assertThat(section.lines()).anySatisfy(line -> {
            assertThat(line.value()).contains("newer.json").contains("newer version of the mod");
            assertThat(line.warning()).isTrue();
        });
        assertThat(section.lines()).anySatisfy(line -> {
            assertThat(line.value()).contains("groups.json");
            assertThat(line.warning()).isFalse();
        });
        reply("cc-diagnostics", Map.of());
        assertThat(platform.reports.files.values().iterator().next())
                .contains("== Saves ==")
                .contains("newer.json")
                .contains("groups.json");
    }

    @Test
    void aModThatIsNotInstalledLeavesItsSavesAndCopiesAloneAndFindsThemWhenItComesBack() throws IOException {
        Path groups = Files.writeString(folder.resolve("groups.json"), OLD);
        Path newer = Files.writeString(folder.resolve("newer.json"), NEWER);
        Path damaged = Files.writeString(folder.resolve("damaged.json"), DAMAGED);
        String upgraded = saves.file("acme", groups, V2).read().orElseThrow();
        saves.file("acme", newer, V1).read();
        saves.file("acme", damaged, V2).read();
        Map<String, String> before = disk();
        // Said outright, not only as "the same as before": a file removed by the upgrade itself must fail here.
        assertThat(before).containsEntry("groups.json.v1", OLD).containsEntry("newer.json", NEWER);
        assertThat(before.get("groups.json")).contains("\"saveVersion\": 2");
        assertThat(before.values()).contains(DAMAGED);
        assertThat(saves.damagedSaves()).isNotEmpty();

        runtime.shutdown();
        FakePlatform again = new FakePlatform();
        ModRuntime next = new ModRuntime(again, RuntimeTestBase.class.getClassLoader());
        try {
            next.setup();
            next.start();
            again.clock.now = again.clock.now.plus(java.time.Duration.ofDays(400));
            again.scheduler.runAll();
            ControlCoreApi.get().saves().protectedSaves();
            ControlCoreApi.get().saves().copies();
            assertThat(disk()).isEqualTo(before);
            assertThat(disk().get("groups.json")).contains("\"saveVersion\": 2");

            SavesApi back = ControlCoreApi.get().saves();
            assertThat(back.file("acme", groups, V2).read()).contains(upgraded);
            back.file("acme", newer, V1).read();
            back.file("acme", damaged, V2).read();
            assertThat(back.copies()).anySatisfy(copy -> {
                assertThat(copy.modId()).isEqualTo("acme");
                assertThat(copy.save()).endsWith("groups.json");
            });
            assertThat(back.protectedSaves())
                    .extracting(ProtectedSave::save)
                    .anyMatch(name -> name.endsWith("newer.json"));
            assertThat(disk()).isEqualTo(before);
        } finally {
            next.shutdown();
        }
    }

    private Map<String, String> disk() throws IOException {
        Map<String, String> found = new java.util.TreeMap<>();
        try (var files = Files.list(folder)) {
            for (Path path : files.toList()) {
                found.put(path.getFileName().toString(), Files.readString(path));
            }
        }
        return found;
    }

    @Test
    void aFileItsModCouldNotMakeIsShownUntilAWriteWorks() throws IOException {
        platform.diskFolder = folder;
        Save save = saves.file("helixcore", folder.resolve("groups.json"), V1);
        assertThat(save.write("[1]").isSuccess()).isTrue();
        String old = Files.readString(folder.resolve("groups.json"));
        assertThat(reply("cc-saves", Map.of())).contains("Every save is being kept");

        save.notMade();

        assertThat(reply("cc-saves", Map.of()))
                .contains("groups.json could not be saved")
                .doesNotContain("Every save is being kept");
        assertThat(save.flush().error().code()).isEqualTo("Saves.Failed");
        assertThat(folder.resolve("groups.json")).hasContent(old);

        assertThat(save.write("[2]").isSuccess()).isTrue();

        assertThat(reply("cc-saves", Map.of())).contains("Every save is being kept");
        assertThat(save.flush().isSuccess()).isTrue();
    }

    @Test
    void aPlayerSaveItsModCouldNotMakeIsShownAlsoAfterPlayerDataReachesTheDisk() {
        Save save = saves.player(admin.id(), "helixcore", "skills", V1);
        assertThat(save.write("[1]").isSuccess()).isTrue();

        save.notMade();

        assertThat(reply("cc-saves", Map.of()))
                .contains("helixcore: skills could not be saved")
                .doesNotContain("Every save is being kept");
        assertThat(save.flush().error().code()).isEqualTo("Saves.Failed");
        assertThat(save.read()).contains("[1]");
        assertThat(reply("cc-saves", Map.of())).contains("helixcore: skills could not be saved");

        assertThat(save.write("[2]").isSuccess()).isTrue();

        assertThat(reply("cc-saves", Map.of())).contains("Every save is being kept");
    }

    @Test
    void aProtectedSaveIsNotListedTwiceForNotBeingMade() throws IOException {
        platform.diskFolder = folder;
        Save save = saves.file("helixcore", Files.writeString(folder.resolve("newer.json"), NEWER), V1);

        save.notMade();

        assertThat(reply("cc-saves", Map.of()))
                .contains("newer version of the mod")
                .doesNotContain("could not be saved");
    }

    @Test
    void aTextThatIsNotJsonIsShownUntilAWriteWorks() throws IOException {
        platform.diskFolder = folder;
        Save file = saves.file("helixcore", folder.resolve("groups.json"), V1);
        Save player = saves.player(admin.id(), "helixcore", "skills", V1);
        assertThat(file.write("[1]").isSuccess()).isTrue();
        assertThat(player.write("[1]").isSuccess()).isTrue();
        String old = Files.readString(folder.resolve("groups.json"));

        assertThat(file.write("not json").error().code()).isEqualTo("Saves.NotJson");
        assertThat(player.write(null).error().code()).isEqualTo("Saves.NotJson");

        assertThat(reply("cc-saves", Map.of()))
                .contains("groups.json could not be saved")
                .contains("helixcore: skills could not be saved");
        assertThat(file.flush().error().code()).isEqualTo("Saves.Failed");
        assertThat(player.flush().error().code()).isEqualTo("Saves.Failed");
        assertThat(folder.resolve("groups.json")).hasContent(old);
        assertThat(player.read()).contains("[1]");

        assertThat(file.write("[2]").isSuccess()).isTrue();
        assertThat(player.write("[2]").isSuccess()).isTrue();

        assertThat(reply("cc-saves", Map.of())).contains("Every save is being kept");
    }

    @Test
    void aTextThatIsNotJsonForAProtectedSaveIsNotListedTwice() throws IOException {
        platform.diskFolder = folder;
        Save save = saves.file("helixcore", Files.writeString(folder.resolve("newer.json"), NEWER), V1);

        assertThat(save.write("not json").error().code()).isEqualTo("Saves.NotJson");

        assertThat(reply("cc-saves", Map.of())).doesNotContain("could not be saved");
    }

    @Test
    void aSaveItsModCouldNotMakeIsOnTheHealthPageAndInTheReport() {
        platform.diskFolder = folder;
        saves.file("helixcore", folder.resolve("groups.json"), V1).notMade();
        saves.player(admin.id(), "helixcore", "skills", V1).notMade();

        HealthApi.Section section = ControlCoreApi.get().health().sections().stream()
                .filter(one -> one.title().equals("Saves"))
                .findFirst()
                .orElseThrow();
        assertThat(section.lines())
                .hasSize(2)
                .allSatisfy(line -> assertThat(line.warning()).isTrue())
                .extracting(HealthApi.Line::value)
                .containsExactlyInAnyOrder(
                        "groups.json could not be saved. The server log says why.",
                        "helixcore: skills could not be saved. The server log says why.");

        assertThat(ControlCoreApi.get().health().writeReport().isSuccess()).isTrue();
        assertThat(platform.reports.files.values().iterator().next())
                .contains("groups.json could not be saved")
                .contains("helixcore: skills could not be saved");
    }

    private void file(String name, String text, SaveFormat format) throws IOException {
        saves.file("helixcore", Files.writeString(folder.resolve(name), text), format)
                .read();
    }

    private PlayerId player(String key, String text) {
        PlayerId player = PlayerId.of(UUID.randomUUID());
        ControlCoreApi.get().playerData().put(player, "helixcore", key, text);
        saves.player(player, "helixcore", key, V2).read();
        return player;
    }

    private Result<Reply> run(String command, Map<String, Object> args) {
        return platform.commands.run(command, admin, args);
    }

    private String reply(String command, Map<String, Object> args) {
        var result = run(command, args);
        assertThat(result.isSuccess()).as(command + " " + args + ": " + result).isTrue();
        return result.value().text().orElse("");
    }
}
