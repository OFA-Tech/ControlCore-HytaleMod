package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A settings file made by a newer ControlCore is left alone, and everything that tells the admin says why. */
class NewerSettingFileRuntimeTest extends RuntimeTestBase {

    private static final SettingId MOTD = SettingId.of("homes:motd");
    private static final OwnFiles.Newer NEWER = new OwnFiles.Newer(2, 1);

    @TempDir
    private Path directory;

    private PlayerInfo admin;
    private PlayerInfo bob;

    @BeforeEach
    void start() {
        platform.settingsDirectory = directory;
        runtime.setup();
        runtime.start();
        ControlCoreApi.get().settings().register(SettingDefinition.player("homes", "motd", SettingType.bool(), true));
        admin = platform.players.join("Admin");
        bob = platform.players.join("Bob");
        platform.deniedNodesFor.put(bob.id(), List.of("admin", "settings"));
        platform.settingPermissions.newer = Optional.of(NEWER);
        platform.ownFileProblems.add(new OwnFiles.Problem(
                directory.resolve("SettingPermissions.json"), Optional.empty(), Optional.of(NEWER)));
    }

    @Test
    void aNewerPermissionsFileLocksPlayerSettingsLikeADamagedOne() {
        var asBob = ControlCoreApi.get().settings().actingFor(bob.id());
        var player = Optional.of(bob.id());

        assertThat(asBob.read(MOTD, player).error().code()).isEqualTo("Settings.PermissionsUnreadable");
        assertThat(asBob.write(MOTD, player, "false").error().code()).isEqualTo("Settings.PermissionsUnreadable");
        assertThat(ControlCoreApi.get()
                        .settings()
                        .actingFor(admin.id())
                        .write(MOTD, Optional.of(admin.id()), "false")
                        .isSuccess())
                .isTrue();
    }

    @Test
    void healthSaysTheFileIsFromANewerVersionAndNotThatItIsDamaged() {
        assertThat(health())
                .contains("SettingPermissions.json was made by a newer version of ControlCore")
                .contains("save version 2")
                .contains("up to 1")
                .contains("Only admins can see and change settings")
                .contains("restart")
                .doesNotContain("can't be read");
    }

    @Test
    void savesNamesTheNewerFileAsSuch() {
        platform.ownFileProblems.add(new OwnFiles.Problem(
                directory.resolve("SettingValues.json"), Optional.empty(), Optional.of(new OwnFiles.Newer(3, 1))));

        assertThat(ControlCoreApi.get().saves().protectedSaves())
                .filteredOn(save -> save.save().endsWith("SettingValues.json"))
                .singleElement()
                .satisfies(save -> {
                    assertThat(save.state()).isEqualTo(Save.State.NEWER);
                    assertThat(save.reason().fallbackText()).contains("3").contains("1");
                });
    }

    @Test
    void theSettingsCheckDoesNotSayAllIsWell() {
        assertThat(check()).doesNotContain("No unknown keys").contains("SettingPermissions.json");
    }

    @Test
    void aSnapshotTakenWhileLockedLeavesThePermissionsOut() {
        platform.commands.run("cc-snapshot-save", admin, Map.of("name", "locked"));

        Snapshot saved = platform.snapshots.snapshots.get("locked");
        assertThat(saved.parts()).isNotEmpty().doesNotContain(Snapshot.Part.PERMISSIONS);
    }

    private String check() {
        return platform.commands
                .run("cc-settings-check", admin, Map.of())
                .fold(
                        reply -> reply.later()
                                .map(later -> later.toCompletableFuture().join())
                                .orElse(reply.text().orElse("")),
                        error -> "refused: " + error.code());
    }

    private String health() {
        return ControlCoreApi.get().health().sections().stream()
                .flatMap(section -> section.lines().stream())
                .map(line -> line.label() + ": " + line.value())
                .collect(Collectors.joining("\n"));
    }
}
