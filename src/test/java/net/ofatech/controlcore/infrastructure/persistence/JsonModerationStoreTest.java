package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;
import net.ofatech.controlcore.domain.model.moderation.ModerationData.StepUse;
import net.ofatech.controlcore.domain.model.moderation.PlayerReport;
import net.ofatech.controlcore.domain.model.moderation.PlayerReport.ReportLine;
import net.ofatech.controlcore.domain.model.moderation.PlayerWarning;
import net.ofatech.controlcore.domain.model.moderation.PlayerWarning.StepStatus;
import net.ofatech.controlcore.domain.model.moderation.ReportStatus;
import net.ofatech.controlcore.domain.model.moderation.StaffNote;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the real file does when it cannot be read: it is left where it is, and says so, so "forget" cannot lie. */
class JsonModerationStoreTest {

    @TempDir
    Path folder;

    private final PlayerId ana = PlayerId.of(UUID.randomUUID());

    private JsonModerationStore store() {
        return new JsonModerationStore(folder.resolve("Moderation.json"), new RecordingLog());
    }

    @Test
    void upgradingANotesOnlyFileKeepsEveryNoteAndBlocksOlderReaders() throws IOException {
        Path file = folder.resolve("Moderation.json");
        Files.writeString(file, """
                {"version":1,"notes":[
                  {"id":"n-1","at":"2026-12-26T10:00:00Z","player":"%s","text":"first"},
                  {"id":"n-2","at":"2026-12-26T11:00:00Z","player":"%s","staff":"%s","text":"second"}
                ]}
                """.formatted(ana.value(), ana.value(), ana.value()));
        JsonModerationStore store = store();
        ModerationData loaded = store.load();
        assertThat(loaded.notes())
                .containsExactly(
                        new StaffNote("n-1", Instant.parse("2026-12-26T10:00:00Z"), ana, Optional.empty(), "first"),
                        new StaffNote("n-2", Instant.parse("2026-12-26T11:00:00Z"), ana, Optional.of(ana), "second"));
        assertThat(store.save(loaded)).isTrue();
        assertThat(JsonFile.GSON
                        .fromJson(Files.readString(file), com.google.gson.JsonObject.class)
                        .get("version")
                        .getAsInt())
                .isGreaterThan(1);
        assertThat(store().load()).isEqualTo(loaded);
    }

    @Test
    void reportsRoundTripAndANewerFileIsNeverOverwritten() throws IOException {
        Path file = folder.resolve("Moderation.json");
        JsonModerationStore store = store();
        Instant now = Instant.parse("2026-12-26T10:00:00Z");
        PlayerId reporter = PlayerId.of(UUID.randomUUID());
        PlayerId reported = PlayerId.of(UUID.randomUUID());
        ModerationData saved = new ModerationData(
                List.of(),
                List.of(),
                List.of(),
                List.of(new PlayerReport(
                        "r-1",
                        now,
                        reporter,
                        reported,
                        "spam",
                        "being mean",
                        ReportStatus.OPEN,
                        Optional.empty(),
                        Optional.empty(),
                        List.of(new ReportLine(reported, "Mia", "hello", now)))));
        assertThat(store.save(saved)).isTrue();
        assertThat(store.load()).isEqualTo(saved);

        // A file from a newer ControlCore is left as it is and never overwritten.
        Files.writeString(file, "{\"version\":99,\"notes\":[],\"warnings\":[],\"steps\":[],\"reports\":[]}");
        assertThat(store.save(ModerationData.EMPTY)).isFalse();
        assertThat(Files.readString(file)).contains("\"version\":99");
        assertThat(store.usable()).isFalse();
    }

    @Test
    void forgettingAPlayerDeletesEditedCopiesNamingThemAsReporterOrReported() throws IOException {
        JsonModerationStore store = store();
        PlayerId other = PlayerId.of(UUID.randomUUID());
        PlayerId unrelated = PlayerId.of(UUID.randomUUID());
        Path file = folder.resolve("Moderation.json");
        PlayerReport byAna = openReport("r-by", ana, other);
        PlayerReport aboutAna = openReport("r-about", other, ana);
        PlayerReport untouched = openReport("r-untouched", other, unrelated);
        Path byCopy = reportCopy(store, file, byAna, "1");
        Path aboutCopy = reportCopy(store, file, aboutAna, "2");
        Path untouchedCopy = reportCopy(store, file, untouched, "3");

        assertThat(store.deleteCopies(Set.of(ana))).isTrue();

        assertThat(byCopy).doesNotExist();
        assertThat(aboutCopy).doesNotExist();
        assertThat(untouchedCopy).exists();
    }

    private Path reportCopy(JsonModerationStore store, Path file, PlayerReport report, String suffix)
            throws IOException {
        assertThat(store.save(new ModerationData(List.of(), List.of(), List.of(), List.of(report))))
                .isTrue();
        return Files.copy(file, folder.resolve("Moderation.json.edited-9999999999999-" + suffix));
    }

    private static PlayerReport openReport(String id, PlayerId reporter, PlayerId reported) {
        return new PlayerReport(
                id,
                Instant.parse("2026-12-26T10:00:00Z"),
                reporter,
                reported,
                "spam",
                "",
                ReportStatus.OPEN,
                Optional.empty(),
                Optional.empty(),
                List.of());
    }

    @Test
    void anExternalNewerReplacementIsNeitherOverwrittenNorCopied() throws IOException {
        Path file = folder.resolve("Moderation.json");
        JsonModerationStore store = store();
        store.load();
        Files.writeString(file, "{\"version\":99,\"notes\":[]}");
        assertThat(store.save(ModerationData.EMPTY)).isFalse();
        assertThat(Files.readString(file)).isEqualTo("{\"version\":99,\"notes\":[]}");
        try (var files = Files.list(folder)) {
            assertThat(files.count()).isEqualTo(1);
        }
    }

    @Test
    void aValidExternalEditCanBeCopiedAndCopiesNamingTheWarnedPlayerCanBeErased() throws IOException {
        Path file = folder.resolve("Moderation.json");
        JsonModerationStore store = store();
        Instant now = Instant.parse("2026-12-26T10:00:00Z");
        var data = new ModerationData(
                List.of(),
                List.of(new PlayerWarning("w-1", now, ana, Optional.empty(), "first reason", "", StepStatus.NONE)),
                List.of(),
                List.of());
        assertThat(store.save(data)).isTrue();
        Files.writeString(file, Files.readString(file).replace("first reason", "edited reason"));
        assertThat(store.save(ModerationData.EMPTY)).isTrue();
        try (var files = Files.list(folder)) {
            assertThat(files.map(path -> path.getFileName().toString()))
                    .anyMatch(name -> name.startsWith("Moderation.json.edited-"));
        }
        assertThat(store.deleteCopies(java.util.Set.of(ana))).isTrue();
        try (var files = Files.list(folder)) {
            assertThat(files.toList()).containsExactly(file);
        }
    }

    @Test
    void largeWarningFileRoundTripsWithoutTruncatingRecordsOrDroppingNotes() throws IOException {
        Instant now = Instant.parse("2026-12-26T10:00:00Z");
        List<PlayerWarning> warnings = java.util.stream.IntStream.range(0, 6000)
                .mapToObj(i -> new PlayerWarning(
                        "w-" + i,
                        now,
                        ana,
                        Optional.of(ana),
                        "x".repeat(200),
                        i == 2 ? "mute 10m" : "",
                        i == 2 ? StepStatus.RAN : StepStatus.NONE))
                .toList();
        var data = new ModerationData(
                List.of(new StaffNote("n-1", now, ana, Optional.empty(), "kept with warnings")),
                warnings,
                List.of(new StepUse(ana, 3, now)),
                List.of());
        assertThat(store().save(data)).isTrue();
        assertThat(Files.size(folder.resolve("Moderation.json"))).isGreaterThan(1_000_000);
        assertThat(store().load()).isEqualTo(data);
    }

    @Test
    void notesReadBackTheSameAndAMissingFileIsReadableAndEmpty() {
        ModerationData saved = new ModerationData(List.of(
                new StaffNote("n-1", Instant.parse("2026-12-26T10:00:00Z"), ana, Optional.empty(), "about Ana")));

        assertThat(store().save(saved)).isTrue();

        JsonModerationStore again = store();
        assertThat(again.load()).isEqualTo(saved);
        assertThat(again.readable()).isTrue();
        assertThat(again.usable()).isTrue();
        assertThat(new JsonModerationStore(folder.resolve("none.json"), new RecordingLog()).readable())
                .isTrue();
    }

    private StaffNote note(String id, PlayerId about) {
        return new StaffNote(id, Instant.parse("2026-12-26T10:00:00Z"), about, Optional.empty(), "text " + id);
    }

    private List<Path> copies() throws IOException {
        try (var files = Files.list(folder)) {
            return files.filter(path -> path.getFileName().toString().startsWith("Moderation.json.edited-"))
                    .toList();
        }
    }

    @Test
    void eraseLeavesNoCopyNamingThePlayerNotEvenTheOneItsOwnSaveMakes() throws IOException {
        PlayerId mia = PlayerId.of(UUID.randomUUID());
        Path file = folder.resolve("Moderation.json");
        JsonModerationStore store = store();
        assertThat(store.save(new ModerationData(List.of(note("n-1", ana))))).isTrue();
        Files.writeString(
                folder.resolve("Moderation.json.edited-1"),
                "broken { " + ana.value().toString().toUpperCase());
        Files.writeString(folder.resolve("Moderation.json.edited-9999999999999"), "about " + mia.value());
        Files.writeString(file, Files.readString(file) + "\n");

        assertThat(store.save(ModerationData.EMPTY)).isTrue();
        assertThat(store.deleteCopies(Set.of(ana))).isTrue();

        assertThat(copies())
                .extracting(path -> path.getFileName().toString())
                .containsExactly("Moderation.json.edited-9999999999999");
        assertThat(Files.readString(file)).doesNotContain(ana.value().toString());
    }

    @Test
    void eraseAlsoTakesOutWhatAHandEditAddedForAPlayerWithNothingInMemory() throws IOException {
        Path file = folder.resolve("Moderation.json");
        JsonModerationStore store = store();
        assertThat(store.save(ModerationData.EMPTY)).isTrue();
        Files.writeString(file, "{\"version\":1,\"notes\":[],\"added\":\"" + ana.value() + "\"}");

        assertThat(store.save(ModerationData.EMPTY)).isTrue();
        assertThat(store.deleteCopies(Set.of(ana))).isTrue();

        assertThat(Files.readString(file)).doesNotContain(ana.value().toString());
        assertThat(copies()).isEmpty();
    }

    @Test
    void eraseFailsWhenACopyCannotBeCleared() throws IOException {
        Files.createDirectory(folder.resolve("Moderation.json.edited-1"));

        assertThat(store().deleteCopies(Set.of(ana))).isFalse();
    }

    @Test
    void aCopyMadeOverAYearAgoIsDeletedAtTheNextReadOrSave() throws IOException {
        long now = System.currentTimeMillis();
        long day = 24L * 60 * 60 * 1000;
        Path old = folder.resolve("Moderation.json.edited-" + (now - 366 * day));
        Path oldSecond = folder.resolve("Moderation.json.edited-" + (now - 366 * day) + "-1");
        Path recent = folder.resolve("Moderation.json.edited-" + (now - 364 * day));
        for (Path copy : List.of(old, oldSecond, recent)) {
            Files.writeString(copy, "x");
        }

        store().load();

        assertThat(copies()).containsExactly(recent);

        Files.writeString(old, "x");
        store().save(ModerationData.EMPTY);

        assertThat(copies()).containsExactly(recent);
    }

    @Test
    void aDamagedFileIsLeftInPlaceAndIsNeitherReadableNorUsable() throws IOException {
        Path file = folder.resolve("Moderation.json");
        Files.writeString(file, "{ this is not json");
        JsonModerationStore store = store();

        assertThat(store.load()).isEqualTo(ModerationData.EMPTY);

        assertThat(store.readable()).isFalse();
        assertThat(store.usable()).isFalse();
        assertThat(store.save(new ModerationData(List.of()))).isFalse();
        assertThat(Files.readString(file)).isEqualTo("{ this is not json");
        try (var files = Files.list(folder)) {
            assertThat(files.count())
                    .as("no copy moved aside that could keep a player's notes")
                    .isEqualTo(1);
        }
    }

    @Test
    void aFileFromANewerVersionIsLeftAsItIsAndIsNeitherReadableNorUsable() throws IOException {
        Path file = folder.resolve("Moderation.json");
        String newer = "{\"version\":99,\"notes\":[]}";
        Files.writeString(file, newer);
        JsonModerationStore store = store();

        assertThat(store.load()).isEqualTo(ModerationData.EMPTY);

        assertThat(store.readable()).isFalse();
        assertThat(store.usable()).isFalse();
        assertThat(store.save(new ModerationData(List.of()))).isFalse();
        assertThat(Files.readString(file)).isEqualTo(newer);
    }

    @Test
    void aFileWithAnEntryThatCannotBeReadIsLeftAsItIsAndIsNeitherReadableNorUsable() throws IOException {
        Path file = folder.resolve("Moderation.json");
        String broken =
                "{\"version\":1,\"notes\":[{\"id\":\"n\",\"at\":\"yesterday\",\"player\":\"x\",\"text\":\"t\"}]}";
        Files.writeString(file, broken);
        JsonModerationStore store = store();

        assertThat(store.load()).isEqualTo(ModerationData.EMPTY);

        assertThat(store.readable()).isFalse();
        assertThat(store.usable()).isFalse();
        assertThat(Files.readString(file)).isEqualTo(broken);
    }
}
