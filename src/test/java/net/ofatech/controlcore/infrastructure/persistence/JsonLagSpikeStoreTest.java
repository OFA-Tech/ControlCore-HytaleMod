package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import net.ofatech.controlcore.domain.model.health.LagSpike;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonLagSpikeStoreTest {

    @TempDir
    Path folder;

    private JsonLagSpikeStore store() {
        return new JsonLagSpikeStore(folder.resolve("LagSpikes.json"), new RecordingLog());
    }

    @Test
    void savedSpikesComeBackTheSameAfterANewStoreOpensTheFile() {
        Instant start = Instant.parse("2026-12-27T10:00:00Z");
        List<LagSpike> spikes = List.of(
                new LagSpike("default", start, start.plusSeconds(40), 40, 6.1, 190.0, 8, 900, "backup"),
                new LagSpike("nether", start.plusSeconds(100), start.plusSeconds(120), 20, -1, 300.0, 2, 50, ""));

        assertThat(store().save(spikes)).isTrue();
        assertThat(store().load()).contains(spikes);
        assertThat(store().newer()).isFalse();
        assertThat(store().problem()).isEmpty();
    }

    @Test
    void noFileGivesAnEmptyHistory() {
        assertThat(store().load()).isEmpty();
        assertThat(store().problem()).isEmpty();
    }

    @Test
    void aDamagedFileMovesAsideAndIsNeverOverwrittenAsEmpty() throws IOException {
        Path file = folder.resolve("LagSpikes.json");
        String damaged = "{ this is not json";
        Files.writeString(file, damaged);
        JsonLagSpikeStore store = store();

        assertThat(store.load()).isEmpty();
        assertThat(store.problem()).isPresent();
        Path kept = store.problem().orElseThrow().keptAs().orElseThrow();
        assertThat(Files.readString(kept)).isEqualTo(damaged);
        assertThat(Files.exists(file)).isFalse();
        assertThat(store.save(List.of())).isTrue();
        assertThat(Files.readString(kept)).isEqualTo(damaged);
    }

    @Test
    void aFileFromANewerVersionIsLeftAloneAndSaidOnce() throws IOException {
        Path file = folder.resolve("LagSpikes.json");
        String newer = "{\"saveVersion\":99,\"spikes\":[]}";
        Files.writeString(file, newer);
        JsonLagSpikeStore store = store();

        assertThat(store.load()).isEmpty();
        assertThat(store.newer()).isTrue();
        assertThat(store.save(List.of())).isFalse();
        assertThat(Files.readString(file)).isEqualTo(newer);
    }

    @Test
    void aWrongShapeSpikesValueDoesNotThrow() throws IOException {
        Path file = folder.resolve("LagSpikes.json");
        Files.writeString(file, "{\"saveVersion\":1,\"spikes\":{\"not\":\"a list\"}}");
        String original = Files.readString(file);
        JsonLagSpikeStore store = store();

        assertThat(store.load()).contains(List.of());
        assertThat(store.save(List.of())).isTrue();
        assertThat(aBeforeRemovalCopy()).isEqualTo(original);
    }

    @Test
    void aSkippedBadEntryKeepsACopyOfTheOriginal() throws IOException {
        Path file = folder.resolve("LagSpikes.json");
        String original = """
                {"saveVersion":1,"spikes":[
                  {"world":"default","start":"+1000000000-12-31T23:59:59Z","end":null,
                   "lengthSeconds":40,"lowestTps":7.5,"worstTickMillis":180.0,"players":3,"entities":90,"during":"backup"},
                  {"world":"default","start":"2026-12-27T10:01:00Z","end":"2026-12-27T10:01:20Z",
                   "lengthSeconds":20,"lowestTps":7.5,"worstTickMillis":180.0,"players":3,"entities":90,"during":"backup"}]}
                """;
        Files.writeString(file, original);
        JsonLagSpikeStore store = store();

        List<LagSpike> loaded = store.load().orElseThrow();
        assertThat(loaded)
                .containsExactly(new LagSpike(
                        "default",
                        Instant.parse("2026-12-27T10:01:00Z"),
                        Instant.parse("2026-12-27T10:01:20Z"),
                        20,
                        7.5,
                        180.0,
                        3,
                        90,
                        "backup"));
        assertThat(store.save(loaded)).isTrue();
        assertThat(aBeforeRemovalCopy()).isEqualTo(original);
    }

    private String aBeforeRemovalCopy() throws IOException {
        try (var files = Files.list(folder)) {
            Path copy = files.filter(path -> path.getFileName().toString().contains(".before-removal-"))
                    .findFirst()
                    .orElseThrow();
            return Files.readString(copy);
        }
    }

    @Test
    void aSpikeStillOpenWhenTheServerStoppedComesBackClosed() {
        Instant start = Instant.parse("2026-12-27T10:00:00Z");
        LagSpike open = new LagSpike("default", start, null, 35, 8.0, 150.0, 4, 100, "restart");

        assertThat(store().save(List.of(open))).isTrue();

        List<LagSpike> loaded = store().load().orElseThrow();
        assertThat(loaded).hasSize(1);
        assertThat(loaded.get(0))
                .isEqualTo(new LagSpike("default", start, start.plusSeconds(35), 35, 8.0, 150.0, 4, 100, "restart"));
    }

    @Test
    void anIncompleteEntryIsSkippedWithoutBreakingTheRest() throws IOException {
        Path file = folder.resolve("LagSpikes.json");
        Files.writeString(file, """
                {"saveVersion":1,"spikes":[null,
                  {"world":"default","start":"2026-12-27T10:00:00Z"},
                  {"world":"default","start":"2026-12-27T10:01:00Z","end":"2026-12-27T10:01:20Z",
                   "lengthSeconds":20,"lowestTps":7.5,"worstTickMillis":180.0,"players":3,"entities":90,"during":"backup"}]}
                """);

        List<LagSpike> loaded = store().load().orElseThrow();
        assertThat(loaded)
                .containsExactly(new LagSpike(
                        "default",
                        Instant.parse("2026-12-27T10:01:00Z"),
                        Instant.parse("2026-12-27T10:01:20Z"),
                        20,
                        7.5,
                        180.0,
                        3,
                        90,
                        "backup"));
    }
}
