package net.ofatech.controlcore.application.guide;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.infrastructure.persistence.DiskSaveFiles;
import net.ofatech.controlcore.infrastructure.persistence.GsonSaveText;
import net.ofatech.controlcore.infrastructure.persistence.JsonPlayerDataStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Guide keeps up to 1,000 keys of 64 characters in one saved player value: nothing in the store may cut that. */
class GuideSaveSizeTest {

    @TempDir
    Path folder;

    @Test
    void thousandKeysOf64CharactersSurviveWritingFlushingAndStartingAgain() {
        Path file = folder.resolve("players.json");
        RecordingLog log = new RecordingLog();
        PlayerId player = PlayerId.of(UUID.randomUUID());
        String json = IntStream.range(0, 1000)
                .mapToObj(number -> "\"" + "mod:" + "k".repeat(56)
                        + String.format("%04d", number).substring(0, 4) + "\"")
                .collect(Collectors.joining(",", "[", "]"));
        assertThat(IntStream.range(0, 1000)
                        .mapToObj(n -> "mod:" + "k".repeat(56) + String.format("%04d", n))
                        .allMatch(key -> key.length() == 64))
                .isTrue();

        Save save = saves(new JsonPlayerDataStore(file, log))
                .player(player, "controlcore", "guide-mod", SaveFormat.version(1));
        assertThat(save.write(json).isSuccess()).isTrue();
        assertThat(save.flush().isSuccess()).isTrue();

        Save again = saves(new JsonPlayerDataStore(file, log))
                .player(player, "controlcore", "guide-mod", SaveFormat.version(1));
        assertThat(again.read()).contains(json);
        assertThat(again.state()).isEqualTo(Save.State.CURRENT);
        assertThat(log.lines).isEmpty();
    }

    private SavesService saves(JsonPlayerDataStore store) {
        RecordingLog log = new RecordingLog();
        return new SavesService(new DiskSaveFiles(log), new GsonSaveText(), store, java.util.List::of, log);
    }
}
