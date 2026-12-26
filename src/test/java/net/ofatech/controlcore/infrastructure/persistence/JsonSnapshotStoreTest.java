package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.keys.CustomKeyBind;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.model.snapshot.RefusedSnapshot;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonSnapshotStoreTest {

    @TempDir
    Path folder;

    @Test
    void aSavedSnapshotReadsBackTheSameAndFilesCopiedInAppear() throws IOException {
        var store = new JsonSnapshotStore(folder, new RecordingLog());
        Snapshot snapshot = new Snapshot(
                "pvp",
                Instant.parse("2026-10-24T12:00:00Z"),
                "Caio",
                EnumSet.allOf(Snapshot.Part.class),
                Set.of("controlcore"),
                Map.of("server:motd", "Fight!"),
                Map.of("controlcore:welcome-message", "Hi"),
                Map.of("custom:warp", "CTRL + R"),
                List.of(new CustomKeyBind("warp", "CTRL + R", "warp spawn", true)),
                Optional.of(Map.of("custom:warp", "replace")),
                Map.of("setting:server:motd", SettingPermission.of("staff.view", "staff.edit")),
                Map.of("Test:Mod", false),
                Map.of("3a030bb2-462f-4acd-93e2-7d2f76cbba79", Map.of("keybind:controlcore:open-preferences", "F")),
                Optional.of(new net.ofatech.controlcore.domain.model.automation.Announcements(
                        true,
                        5,
                        net.ofatech.controlcore.domain.model.automation.Announcements.Order.RANDOM,
                        net.ofatech.controlcore.domain.model.automation.Announcements.Channel.TOAST,
                        2,
                        List.of(new net.ofatech.controlcore.domain.model.automation.Announcements.Item(
                                "1", "Vote!", false)))),
                true,
                false);

        store.save(snapshot);
        Files.copy(folder.resolve("pvp.json"), folder.resolve("copied.json"));
        // Same time as pvp; as file names "pvp-2.json" comes before "pvp.json", as names after "pvp".
        Files.copy(folder.resolve("pvp.json"), folder.resolve("pvp-2.json"));
        Files.writeString(folder.resolve("Bad Name.json"), "{}");
        Files.writeString(folder.resolve("broken.json"), "{not json");

        var reloaded = new JsonSnapshotStore(folder, new RecordingLog());
        assertThat(reloaded.find("pvp")).contains(snapshot);
        assertThat(reloaded.all()).extracting(Snapshot::name).containsExactly("copied", "pvp", "pvp-2");
        assertThat(reloaded.delete("copied")).isTrue();
        assertThat(reloaded.find("copied")).isEmpty();
    }

    @Test
    void aFileFromANewerFormatIsRefusedByNameAndLeftExactlyAsItIs() throws IOException {
        var log = new RecordingLog();
        var store = new JsonSnapshotStore(folder, log);
        String content = "{\"format\": 2, \"createdAt\": \"2026-10-24T12:00:00Z\", \"parts\": [\"config\"],"
                + " \"config\": {\"server:motd\": \"Hi\"}, \"somethingNew\": {\"a\": 1}}";
        Files.writeString(folder.resolve("future.json"), content);

        assertThat(store.find("future")).isEmpty();
        assertThat(store.all()).isEmpty();
        assertThat(store.refused("future")).hasValueSatisfying(refused -> {
            assertThat(refused.why()).isEqualTo(RefusedSnapshot.Why.NEWER_FORMAT);
            assertThat(refused.detail()).isEqualTo("2");
        });
        assertThat(store.refused()).extracting(RefusedSnapshot::name).containsExactly("future");
        assertThat(store.delete("future")).isFalse();
        assertThat(store.save(oneSnapshot("future")).isFailure()).isTrue();
        assertThat(Files.readString(folder.resolve("future.json"))).isEqualTo(content);
        assertThat(log.lines)
                .filteredOn(line -> line.startsWith("WARN") && line.contains("future"))
                .hasSize(1);
    }

    @Test
    void aFileWithAnUnknownPartIsRefusedWithTheNameOfThePartAndLeftAsItIs() throws IOException {
        var store = new JsonSnapshotStore(folder, new RecordingLog());
        String content = "{\"format\": 1, \"createdAt\": \"2026-10-24T12:00:00Z\", \"parts\": [\"config\", \"weather\","
                + " \"Teleports\"], \"config\": {\"server:motd\": \"Hi\"}}";
        Files.writeString(folder.resolve("odd.json"), content);

        assertThat(store.find("odd")).isEmpty();
        assertThat(store.all()).isEmpty();
        assertThat(store.refused("odd")).hasValueSatisfying(refused -> {
            assertThat(refused.why()).isEqualTo(RefusedSnapshot.Why.UNKNOWN_PART);
            assertThat(refused.detail()).isEqualTo("weather, Teleports");
        });
        assertThat(store.save(oneSnapshot("odd")).isFailure()).isTrue();
        assertThat(Files.readString(folder.resolve("odd.json"))).isEqualTo(content);
    }

    @Test
    void aFileWithTheCurrentFormatOrNoFormatAtAllStillLoadsAndSavingAWrittenFileKeepsItsFormat() throws IOException {
        var store = new JsonSnapshotStore(folder, new RecordingLog());
        Files.writeString(
                folder.resolve("old.json"),
                "{\"createdAt\": \"2026-10-24T12:00:00Z\", \"parts\": [\"CONFIG\"], \"config\": {\"server:motd\": \"Hi\"}}");
        store.save(oneSnapshot("new"));

        assertThat(store.find("old")).isPresent();
        assertThat(store.find("new")).isPresent();
        assertThat(store.refused()).isEmpty();
        assertThat(Files.readString(folder.resolve("new.json"))).contains("\"format\": " + Snapshot.FORMAT);
    }

    @Test
    void aRefusedFileIsListedAgainAfterItIsRemovedAndNeverAfterAReplacementFromAnOlderFormat() throws IOException {
        var store = new JsonSnapshotStore(folder, new RecordingLog());
        Files.writeString(folder.resolve("future.json"), "{\"format\": 9, \"createdAt\": \"2026-10-24T12:00:00Z\"}");
        assertThat(store.refused()).hasSize(1);

        Files.delete(folder.resolve("future.json"));

        assertThat(store.refused()).isEmpty();
        assertThat(store.save(oneSnapshot("future")).isSuccess()).isTrue();
        assertThat(store.find("future")).isPresent();
    }

    private static Snapshot oneSnapshot(String name) {
        return new Snapshot(
                name,
                Instant.parse("2026-10-24T12:00:00Z"),
                "Caio",
                EnumSet.of(Snapshot.Part.CONFIG),
                Set.of(),
                Map.of("server:motd", "Fight!"),
                Map.of(),
                Map.of(),
                List.of(),
                Optional.empty(),
                Map.of(),
                Map.of(),
                Map.of(),
                Optional.empty(),
                false,
                false);
    }
}
