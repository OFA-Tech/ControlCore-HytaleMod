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

    private static ChangeRecord at(long id, String at) {
        return record(id, at, ChangeRecord.Actor.MOD);
    }

    /** A folder where the month's file goes, so every write of it fails. */
    private Path block(String month) throws IOException {
        return Files.createDirectories(folder.resolve(month + ".jsonl"));
    }

    private static java.util.List<Long> ids(JsonLinesChangeLog log) {
        return log.since(Instant.EPOCH).stream().map(ChangeRecord::id).toList();
    }

    @Test
    void linesThatCouldNotBeWrittenGoInFirstAndInOrder() throws IOException {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        Path file = block("2026-10");
        log.append(at(1, "2026-10-01T00:00:00Z"));
        log.append(at(2, "2026-10-02T00:00:00Z"));
        Files.delete(file);

        log.append(at(3, "2026-10-03T00:00:00Z"));

        assertThat(Files.readAllLines(file))
                .map(line -> line.substring(0, 7))
                .containsExactly("{\"id\":1", "{\"id\":2", "{\"id\":3");
        assertThat(SafeFile.unsaved()).doesNotContain(file);
    }

    @Test
    void theWarningStaysWhileAnyLineWaitsAlsoInAnotherMonth() throws IOException {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        Path october = block("2026-10");
        Path november = block("2026-11");
        log.append(at(1, "2026-10-01T00:00:00Z"));
        log.append(at(2, "2026-11-01T00:00:00Z"));
        Files.delete(october);

        log.append(at(3, "2026-11-02T00:00:00Z"));

        assertThat(SafeFile.unsaved()).contains(october, november);
        Files.delete(november);
        log.flush();
        assertThat(SafeFile.unsaved()).doesNotContain(october, november);
        assertThat(ids(log)).containsExactly(1L, 2L, 3L);
    }

    @Test
    void onlyAThousandLinesWaitAndADropIsToldUntilRestart() throws IOException {
        var console = new RecordingLog();
        var log = new JsonLinesChangeLog(folder, console);
        Path file = block("2026-10");
        for (int id = 1; id <= 1001; id++) {
            log.append(at(id, "2026-10-01T00:00:00Z"));
        }
        Files.delete(file);

        log.flush();

        assertThat(ids(log)).hasSize(1000).startsWith(2L).endsWith(1001L);
        assertThat(console.contains("dropped")).isTrue();
        assertThat(SafeFile.unsaved()).contains(file);
    }

    @Test
    void aHalfWrittenLineDoesNotSwallowTheNextOne() throws IOException {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        Files.writeString(folder.resolve("2026-10.jsonl"), "{\"id\":1,\"at\":");

        log.append(at(2, "2026-10-02T00:00:00Z"));

        assertThat(ids(log)).containsExactly(2L);
    }

    @Test
    void aLineThatReachedTheDiskBeforeTheErrorIsNotWrittenTwice() throws IOException {
        var failOnce = new java.util.concurrent.atomic.AtomicBoolean(true);
        var log = new JsonLinesChangeLog(folder, new RecordingLog(), (file, bytes) -> {
            Files.write(file, bytes, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            if (failOnce.getAndSet(false)) {
                throw new IOException("disk said no after writing");
            }
        });
        log.append(at(1, "2026-10-01T00:00:00Z"));

        log.append(at(2, "2026-10-02T00:00:00Z"));

        assertThat(ids(log)).containsExactly(1L, 2L);
        assertThat(SafeFile.unsaved()).doesNotContain(folder.resolve("2026-10.jsonl"));
    }

    @Test
    void historyTheAdminDeletedDoesNotComeBackFromTheWaitingLines() throws IOException {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        Path file = block("2026-10");
        log.append(at(1, "2026-10-01T00:00:00Z"));
        log.append(at(2, "2026-10-20T00:00:00Z"));

        ChangeLogStore.Removed removed = log.deleteRecordsBefore(Instant.parse("2026-10-05T00:00:00Z"));
        Files.delete(file);
        log.flush();

        assertThat(removed.all()).isEqualTo(1);
        assertThat(ids(log)).containsExactly(2L);
    }

    @Test
    void oldMonthsStillWaitingGoWithTheOldMonths() throws IOException {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        Path file = block("2026-08");
        log.append(at(1, "2026-08-01T00:00:00Z"));
        Files.delete(file);

        log.deleteBefore(Instant.parse("2026-10-01T00:00:00Z"));
        log.flush();

        assertThat(ids(log)).isEmpty();
        assertThat(SafeFile.unsaved()).doesNotContain(file);
    }

    @Test
    void droppingAnOldWaitingMonthKeepsTheWarningWhileANewerLineWaits() throws IOException {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        Path august = block("2026-08");
        block("2026-10");
        log.append(at(1, "2026-08-01T00:00:00Z"));
        log.append(at(2, "2026-10-01T00:00:00Z"));

        log.deleteBefore(Instant.parse("2026-09-01T00:00:00Z"));

        assertThat(SafeFile.unsaved()).contains(august);
    }

    @Test
    void aLineCutInsideALetterHidesOnlyItself() throws IOException {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        log.append(at(1, "2026-10-01T00:00:00Z"));
        Path file = folder.resolve("2026-10.jsonl");
        byte[] cut = {'{', '"', 'b', 'y', '"', ':', '"', (byte) 0xC3, '\n'};
        Files.write(file, cut, java.nio.file.StandardOpenOption.APPEND);
        log.append(at(2, "2026-10-20T00:00:00Z"));

        assertThat(ids(log)).containsExactly(1L, 2L);
        assertThat(log.deleteRecordsBefore(Instant.parse("2026-10-05T00:00:00Z"))
                        .all())
                .isEqualTo(1);
        assertThat(ids(log)).containsExactly(2L);
        assertThat(new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.ISO_8859_1))
                .startsWith("{\"by\":\"\u00c3");
    }

    @Test
    void aCleanUpThatFailsIsShownUntilALaterOneWorks() throws IOException {
        var log = new JsonLinesChangeLog(folder, new RecordingLog());
        log.append(at(1, "2026-10-01T00:00:00Z"));
        log.append(at(2, "2026-10-20T00:00:00Z"));
        Path october = folder.resolve("2026-10.jsonl");
        Path inTheWay = Files.createDirectory(folder.resolve("2026-10.jsonl.tmp"));
        Path august = block("2026-08");
        Path keeps = Files.createFile(august.resolve("x"));

        log.deleteRecordsBefore(Instant.parse("2026-10-05T00:00:00Z"));
        log.deleteBefore(Instant.parse("2026-09-01T00:00:00Z"));
        log.append(at(3, "2026-10-21T00:00:00Z"));

        assertThat(SafeFile.unsaved()).contains(october, august);
        Files.delete(inTheWay);
        Files.delete(keeps);
        log.deleteRecordsBefore(Instant.parse("2026-10-05T00:00:00Z"));
        log.deleteBefore(Instant.parse("2026-09-01T00:00:00Z"));
        assertThat(SafeFile.unsaved()).doesNotContain(october, august);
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
