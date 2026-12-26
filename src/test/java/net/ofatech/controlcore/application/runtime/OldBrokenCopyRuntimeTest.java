package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.SettingsIssue;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A server left with only SettingPermissions.json.broken-time by 0.22.2 or older is locked, and says so everywhere. */
class OldBrokenCopyRuntimeTest extends RuntimeTestBase {

    private static final SettingId MOTD = SettingId.of("homes:motd");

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
        platform.settingPermissions.movedAside = directory.resolve("SettingPermissions.json.broken-1766000000000");
    }

    @Test
    void settingsAreForAdminsOnlyUntilTheLockEnds() {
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

        platform.settingPermissions.movedAside = null;
        assertThat(asBob.write(MOTD, player, "false").isSuccess()).isTrue();
    }

    @Test
    void healthNamesTheNewestCopyAndTheWaysOut() {
        assertThat(health())
                .contains("SettingPermissions.json.broken-1766000000000")
                .contains("rename")
                .contains("{}")
                .contains("old rules are gone")
                .contains("restart")
                .contains("Only admins can see and change settings");

        platform.settingPermissions.movedAside = null;
        assertThat(health()).doesNotContain("SettingPermissions.json");
    }

    @Test
    void healthSaysWhenTheFolderCouldNotBeListed() {
        platform.settingPermissions.movedAside = null;
        platform.settingPermissions.folderUnlisted = true;

        assertThat(health())
                .contains("could not be listed")
                .contains("Only admins can see and change settings")
                .contains("restart");
    }

    @Test
    void theSettingsCheckDoesNotSayAllIsWellAndNamesTheCopy() {
        String command = check();

        assertThat(command)
                .doesNotContain("No unknown keys")
                .contains("SettingPermissions.json.broken-1766000000000")
                .contains("only admins");
        assertThat(ControlCoreApi.get().settingsCheck().check().join().value()).anySatisfy(issue -> {
            assertThat(issue.file()).isEqualTo("SettingPermissions.json");
            assertThat(issue.line()).isZero();
            assertThat(issue.kind()).isEqualTo(SettingsIssue.Kind.UNREADABLE_FILE);
        });
        assertThat(health()).contains("Last check: 1 problem");
    }

    @Test
    void theSettingsCheckDoesNotSayAllIsWellWhenTheFolderCouldNotBeListed() {
        platform.settingPermissions.movedAside = null;
        platform.settingPermissions.folderUnlisted = true;

        assertThat(check()).doesNotContain("No unknown keys").contains("SettingPermissions.json");
    }

    @Test
    void theSettingsCheckSaysNothingOfTheRulesOnceTheLockHasEnded() {
        platform.settingPermissions.movedAside = null;

        assertThat(check()).contains("No unknown keys");
    }

    @Test
    void aSnapshotTakenWhileLockedLeavesThePermissionsOutAndRestoringItKeepsTheRules() {
        platform.commands.run("cc-snapshot-save", admin, Map.of("name", "locked"));

        Snapshot saved = platform.snapshots.snapshots.get("locked");
        assertThat(saved.parts()).isNotEmpty().doesNotContain(Snapshot.Part.PERMISSIONS);
        assertThat(saved.permissions()).isEmpty();
        platform.settingPermissions.movedAside = null;
        platform.commands.run("cc-perm", admin, Map.of("target", "homes:motd", "side", "edit", "node", "staff.motd"));

        platform.commands.run("cc-snapshot-restore", admin, Map.of("name", "locked"));

        assertThat(platform.settingPermissions.all()).containsKey("setting:homes:motd");
    }

    @Test
    void restoringASnapshotWithRulesWhileLockedWritesNothingAndRemovesNothing() {
        platform.settingPermissions.movedAside = null;
        platform.commands.run("cc-perm", admin, Map.of("target", "homes:motd", "side", "edit", "node", "staff.motd"));
        platform.commands.run("cc-snapshot-save", admin, Map.of("name", "with-rules"));
        platform.commands.run("cc-perm", admin, Map.of("target", "homes:motd", "side", "edit", "node", "other.node"));
        var before = platform.settingPermissions.all();
        platform.settingPermissions.movedAside = directory.resolve("SettingPermissions.json.broken-1766000000000");

        platform.commands.run("cc-snapshot-restore", admin, Map.of("name", "with-rules"));

        assertThat(platform.settingPermissions.all()).isEqualTo(before);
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
