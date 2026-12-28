package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.model.server.SlowdownState;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FailedSaveTest {

    @Test
    void aHistoryLineTheDiskRefusesIsRememberedAndLogged() throws Exception {
        Path path = Files.createDirectory(folder.resolve("2026-10.jsonl"));

        new JsonLinesChangeLog(folder, log)
                .append(new ChangeRecord(
                        1,
                        Instant.parse("2026-10-02T10:00:00Z"),
                        ChangeRecord.Actor.MOD,
                        ChangeRecord.Source.API,
                        ChangeRecord.Kind.MOD_ACTION,
                        "world:default",
                        "",
                        "",
                        false,
                        0,
                        Optional.empty()));

        assertThat(log.lines).isNotEmpty();
        assertThat(SafeFile.unsaved()).contains(path);
    }

    @TempDir
    Path folder;

    private final RecordingLog log = new RecordingLog();

    @Test
    void aWriteTheDiskRefusesKeepsTheOldFileAndIsRememberedUntilOneWorks() throws Exception {
        Path path = folder.resolve("values.json");
        JsonFile file = new JsonFile(path, log, "values");
        assertThat(file.write("old", String.class)).isTrue();
        Path blocked = Files.createDirectory(folder.resolve("values.json.tmp"));

        assertThat(file.write("new", String.class)).isFalse();

        assertThat(path).hasContent("\"old\"");
        assertThat(log.contains("Could not save values")).isTrue();
        assertThat(SafeFile.unsaved()).contains(path);

        Files.delete(blocked);
        assertThat(file.write("new", String.class)).isTrue();
        assertThat(SafeFile.unsaved()).doesNotContain(path);
    }

    @Test
    void slowdownStateAndShortcutsAreReadBackAsWritten() {
        Path path = folder.resolve("slowdown.json");
        SlowdownState state = new SlowdownState(12, 8, 6, List.of("default"));
        assertThat(new JsonSlowdownStore(path, log).save(state)).isTrue();
        assertThat(new JsonSlowdownStore(path, log).load()).isEqualTo(state);

        GsonShortcutFile shortcuts = new GsonShortcutFile(folder.resolve("shortcuts.json"));
        List<Shortcut> saved = List.of(Shortcut.of("Day", "time day").withConfirm());
        assertThat(shortcuts.read(shortcuts.write(saved))).isEqualTo(saved);
    }

    @Test
    void aValueGsonRefusesIsAFailedSaveAndNotAThrow() {
        Path path = folder.resolve("number.json");
        JsonFile file = new JsonFile(path, log, "a number");
        assertThat(file.write(1.0, Double.class)).isTrue();

        assertThat(file.write(Double.NaN, Double.class)).isFalse();

        assertThat(path).hasContent("1.0");
        assertThat(log.contains("Could not save a number")).isTrue();
        assertThat(SafeFile.unsaved()).contains(path);
    }
}
