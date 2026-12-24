package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonPlayerDataStoreTest {

    @TempDir
    Path folder;

    private final PlayerId player = PlayerId.of(UUID.randomUUID());

    @Test
    void persistsOnFlushAndReloads() {
        Path file = folder.resolve("data/players.json");
        JsonPlayerDataStore store = new JsonPlayerDataStore(file, new RecordingLog());
        store.put(player, "key", "value");
        assertThat(file).doesNotExist();

        store.flush();

        assertThat(file).exists();
        assertThat(new JsonPlayerDataStore(file, new RecordingLog()).get(player, "key"))
                .contains("value");
    }

    @Test
    void anErrorThatGsonWrapsIsAFailedWrite() {
        JsonFile file = new JsonFile(folder.resolve("players.json"), new RecordingLog(), "player data");

        // Gson may not look inside JDK classes and says so with the exception it also wraps disk errors in.
        assertThat(file.write(new java.util.Random(), java.util.Random.class)).isFalse();
    }

    @Test
    void startsEmptyWhenTheFileIsCorrupt() throws Exception {
        Path file = folder.resolve("players.json");
        Files.writeString(file, "{ not json");
        RecordingLog log = new RecordingLog();

        JsonPlayerDataStore store = new JsonPlayerDataStore(file, log);

        assertThat(store.get(player, "key")).isEmpty();
        assertThat(log.contains("Could not read player data")).isTrue();
        assertThat(file).doesNotExist();
        try (var broken = Files.list(folder)) {
            assertThat(broken.filter(p -> p.getFileName().toString().startsWith("players.json.broken-")))
                    .singleElement()
                    .satisfies(p -> assertThat(p).hasContent("{ not json"));
        }
    }
}
