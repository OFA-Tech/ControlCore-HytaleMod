package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
            assertThat(store.unwritable()).as(store.getClass().getSimpleName()).contains(locked);
        }
        for (OwnFile store : stores(fine)) {
            assertThat(store.unwritable()).as(store.getClass().getSimpleName()).isEmpty();
        }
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
