package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OwnFilesTest {

    @TempDir
    Path folder;

    private final RecordingLog log = new RecordingLog();

    @Test
    void aStoreNamesItsFileOnlyWhenItCannotBeOpened() throws IOException {
        Path locked = Files.createDirectory(folder.resolve("locked.json"));
        Path fine = folder.resolve("fine.json");

        for (OwnFile store : stores(locked)) {
            assertThat(store.problem())
                    .as(store.getClass().getSimpleName())
                    .contains(new OwnFiles.Problem(locked, Optional.empty()));
        }
        for (OwnFile store : stores(fine)) {
            assertThat(store.problem()).as(store.getClass().getSimpleName()).isEmpty();
        }
    }

    @Test
    void aStoreSaysWhereItsDamagedFileWent() throws IOException {
        Path damaged = Files.writeString(folder.resolve("players.json"), "{ broken");

        OwnFiles.Problem problem =
                new JsonPlayerDataStore(damaged, log).problem().orElseThrow();

        assertThat(problem.file()).isEqualTo(damaged);
        assertThat(problem.keptAs().orElseThrow()).hasContent("{ broken");
    }

    private List<OwnFile> stores(Path file) {
        var maintenance = new JsonMaintenanceStore(file, log);
        maintenance.load();
        var restore = new JsonPendingRestoreStore(file, folder.resolve("copies"), log);
        restore.load();
        var announcements = new JsonAnnouncementStore(file, log);
        announcements.load();
        var rules = new JsonAutomationRuleStore(file, log);
        rules.all();
        return List.of(
                maintenance,
                restore,
                announcements,
                rules,
                new JsonSettingStore(file, log),
                new JsonPlayerDataStore(file, log),
                new JsonActiveProfileStore(file, log),
                new JsonKeyBindStore(file, log),
                new JsonKeyGameActionStore(file, log),
                new JsonCustomKeyBindStore(file, log),
                new JsonSettingPermissionStore(file, log));
    }
}
