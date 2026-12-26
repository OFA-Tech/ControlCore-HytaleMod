package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;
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
