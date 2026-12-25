package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ModEntry;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonLinesChangeLogTest {

    @TempDir
    Path folder;

    @Test
    void recordsSurviveARestartInMonthlyFiles() {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        PlayerId caio = PlayerId.of(UUID.randomUUID());
        log.append(record(1, "2026-09-30T23:00:00Z", ChangeRecord.Actor.player(caio, "Caio")));
        log.append(record(2, "2026-10-02T10:00:00Z", ChangeRecord.Actor.MOD));

        var reloaded = new JsonLinesChangeLog(folder, new RecordingLog());

        assertThat(folder.resolve("2026-09.jsonl")).exists();
        assertThat(folder.resolve("2026-10.jsonl")).exists();
        assertThat(reloaded.since(Instant.parse("2026-01-01T00:00:00Z")))
                .extracting(ChangeRecord::id)
                .containsExactly(1L, 2L);
        ChangeRecord first =
                reloaded.since(Instant.parse("2026-01-01T00:00:00Z")).getFirst();
        assertThat(first.actor().player()).contains(caio);
        assertThat(first.oldValue()).isEqualTo("a\u001fb");
        assertThat(reloaded.since(Instant.parse("2026-10-01T00:00:00Z")))
                .extracting(ChangeRecord::id)
                .containsExactly(2L);
    }

    @Test
    void oldMonthsAreDeletedAndBrokenLinesSkipped() throws IOException {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        log.append(record(1, "2026-08-15T00:00:00Z", ChangeRecord.Actor.MOD));
        log.append(record(2, "2026-10-15T00:00:00Z", ChangeRecord.Actor.MOD));
        Files.writeString(folder.resolve("2026-10.jsonl"), "not json\n", java.nio.file.StandardOpenOption.APPEND);

        log.deleteBefore(Instant.parse("2026-09-10T00:00:00Z"));

        assertThat(folder.resolve("2026-08.jsonl")).doesNotExist();
        assertThat(log.since(Instant.EPOCH)).extracting(ChangeRecord::id).containsExactly(2L);
    }

    @Test
    void aModsEntryComesBackWholeAndIsCountedWhenCleared() {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        var entry = new ModEntry(
                "OFATech:Eclipse",
                Text.key("eclipse.started", "Started {what}").with("what", "one"),
                true,
                java.util.Optional.of("eclipse-7"));
        log.append(new ChangeRecord(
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
                java.util.Optional.of(entry)));
        log.append(record(2, "2026-10-02T11:00:00Z", ChangeRecord.Actor.MOD));

        assertThat(log.since(Instant.EPOCH).getFirst().mod()).contains(entry);
        assertThat(log.deleteRecordsBefore(Instant.MAX)).isEqualTo(new ChangeLogStore.Removed(2, 1));
    }

    /** An older ControlCore rewrites the file the same way, so it keeps the lines it cannot read. */
    @Test
    void aLineOfAnUnknownKindIsKeptAsItIsWhenTheFileIsRewritten() throws IOException {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        log.append(record(1, "2026-10-01T00:00:00Z", ChangeRecord.Actor.MOD));
        Path file = folder.resolve("2026-10.jsonl");
        String later =
                "{\"id\":2,\"at\":\"2026-10-20T00:00:00Z\",\"source\":\"API\",\"kind\":\"LATER\",\"target\":\"a\"}";
        Files.writeString(file, later + "\n", java.nio.file.StandardOpenOption.APPEND);

        log.deleteRecordsBefore(Instant.parse("2026-10-05T00:00:00Z"));

        assertThat(Files.readAllLines(file)).containsExactly(later);
        assertThat(log.since(Instant.EPOCH)).isEmpty();
    }

    private static ChangeRecord record(long id, String at, ChangeRecord.Actor actor) {
        return new ChangeRecord(
                id,
                Instant.parse(at),
                actor,
                ChangeRecord.Source.PANEL,
                ChangeRecord.Kind.CUSTOM_BIND,
                "custom:warp",
                "a\u001fb",
                "",
                false,
                0);
    }
}
