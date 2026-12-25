package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsFileSafetyTest {

    @TempDir
    private Path directory;

    private final RecordingLog log = new RecordingLog();

    @Test
    void noValueFromAWronglyShapedPermissionReachesTheLog() throws IOException {
        Path file = write("SettingPermissions.json", """
                {"a": "s3cr3t-text", "b": ["s3cr3t-list"], "c": 90817263,
                 "d": {"view": {"x": "s3cr3t-object"}}, "e": {"edit": ["s3cr3t-one", "s3cr3t-two"]},
                 "f": {"view": ["s3cr3t-single"]}}
                """);

        JsonSettingPermissionStore store = new JsonSettingPermissionStore(file, log);

        assertThat(log.lines).hasSize(6).noneMatch(line -> line.contains("s3cr3t") || line.contains("90817263"));
        assertThat(store.all()).isEmpty();
    }

    @Test
    void noValueFromAFileThatCannotBeParsedReachesTheLog() throws IOException {
        Path file = write("Typed.json", "{\"n\": \"s3cr3t\"}");

        new JsonFile(file, log, "numbers").read(new TypeToken<Map<String, Integer>>() {}.getType());

        assertThat(log.lines).hasSize(1).noneMatch(line -> line.contains("s3cr3t"));
    }

    @Test
    void noValueFromADamagedSnapshotReachesTheLog() throws IOException {
        write("one.json", "{\"createdAt\": \"s3cr3t\", \"settings\": {}}");

        new JsonSnapshotStore(directory, log).all();

        assertThat(log.lines).isNotEmpty().noneMatch(line -> line.contains("s3cr3t"));
    }

    @Test
    void aFileEditedByHandIsCopiedBeforeItIsSavedOver() throws IOException {
        Path file = write("SettingValues.json", "{\"controlcore:a\": \"1\"}");
        JsonSettingStore store = new JsonSettingStore(file, log);

        Files.writeString(file, "{\"controlcore:a\": \"by-hand-one\"}");
        save(store, "2");
        Files.writeString(file, "{\"controlcore:a\": \"by-hand-two\"}");
        save(store, "3");
        save(store, "4");

        assertThat(copies()).hasSize(2);
        assertThat(copies().stream().map(SettingsFileSafetyTest::read))
                .anyMatch(text -> text.contains("by-hand-one"))
                .anyMatch(text -> text.contains("by-hand-two"));
        assertThat(read(file)).contains("\"4\"");
        assertThat(log.lines).hasSize(2).noneMatch(line -> line.contains("by-hand"));
    }

    @Test
    void aFileDeletedByHandIsWrittenAgain() throws IOException {
        Path file = write("SettingValues.json", "{\"controlcore:a\": \"1\"}");
        JsonSettingStore store = new JsonSettingStore(file, log);

        Files.delete(file);
        save(store, "2");

        assertThat(read(file)).contains("\"2\"");
        assertThat(copies()).isEmpty();
    }

    @Test
    void anEditThatCannotBeCopiedIsNotSavedOver() throws IOException {
        // Long enough that the name of a copy is too long for the file system.
        Path file = write("v".repeat(240) + ".json", "{}");
        JsonSettingStore store = new JsonSettingStore(file, log);

        Files.writeString(file, "{\"controlcore:a\": \"by-hand\"}");
        save(store, "2");

        assertThat(read(file)).contains("by-hand");
        assertThat(log.lines).isNotEmpty().noneMatch(line -> line.contains("by-hand\""));
    }

    @Test
    void aLoneSurrogateInAnUnknownEntryDoesNotStopSaves() throws IOException {
        Path file = write(
                "SettingValues.json", "{\"other\": \"\\ud800\", \"\\udc00key\": 1, \"pair\": \"\\ud83d\\ude00\"}");

        save(new JsonSettingStore(file, log), "2");

        assertThat(read(file)).contains("\"2\"", "\\ud800", "\\udc00key", "\ud83d\ude00");
        assertThat(log.lines).noneMatch(line -> line.startsWith("ERROR"));
    }

    @Test
    void savesAtTheSameTimeAllSucceed() throws Exception {
        JsonFile file = new JsonFile(directory.resolve("Together.json"), log, "numbers");
        CountDownLatch go = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        List<Boolean> saved = java.util.Collections.synchronizedList(new ArrayList<>());
        for (int i = 0; i < 8; i++) {
            threads.add(Thread.ofPlatform().start(() -> {
                try {
                    go.await();
                } catch (InterruptedException e) {
                    return;
                }
                for (int n = 0; n < 25; n++) {
                    saved.add(file.write(Map.of("n", n), Map.class));
                }
            }));
        }
        go.countDown();
        for (Thread thread : threads) {
            thread.join();
        }

        assertThat(saved).hasSize(200).containsOnly(true);
        assertThat(copies()).isEmpty();
    }

    @Test
    void aFailedSaveIsTriedAgainAndARefusedRuleChangesNothing() throws IOException {
        Path values = directory.resolve("SettingValues.json");
        Path rules = directory.resolve("SettingPermissions.json");
        JsonSettingStore store = new JsonSettingStore(values, log);
        JsonSettingPermissionStore permissions = new JsonSettingPermissionStore(rules, log);
        Path blockValues = Files.createDirectories(
                directory.resolve("SettingValues.json.tmp").resolve("x"));
        Path blockRules = Files.createDirectories(
                directory.resolve("SettingPermissions.json.tmp").resolve("x"));

        save(store, "2");
        assertThat(permissions.put("controlcore:a", SettingPermission.of("a.view", null)))
                .isFalse();
        assertThat(values).doesNotExist();
        assertThat(rules).doesNotExist();
        assertThat(permissions.all()).isEmpty();

        unblock(blockValues);
        unblock(blockRules);
        store.flush();
        assertThat(read(values)).contains("\"2\"");
        assertThat(permissions.put("controlcore:a", SettingPermission.of("a.view", null)))
                .isTrue();
    }

    @Test
    void aDamagedPermissionsFileIsKeptAndReportedAndALockedOneIsLeftAlone() throws IOException {
        Path damaged = write("Damaged.json", "{ broken");
        JsonSettingPermissionStore store = new JsonSettingPermissionStore(damaged, log);
        assertThat(store.all()).isEmpty();
        assertThat(store.problem()).isPresent();
        assertThat(damaged).doesNotExist();

        Path locked = Files.createDirectories(directory.resolve("Locked.json"));
        JsonSettingPermissionStore unopened = new JsonSettingPermissionStore(locked, log);
        assertThat(unopened.put("controlcore:a", SettingPermission.of("a.view", null)))
                .isFalse();
        assertThat(unopened.problem()).isPresent();
        assertThat(locked).isDirectory();
    }

    private static void unblock(Path inner) throws IOException {
        Files.delete(inner);
        Files.delete(inner.getParent());
    }

    private static void save(JsonSettingStore store, String value) {
        store.put(SettingId.of("controlcore:a"), value);
        store.flush();
    }

    private Path write(String name, String text) throws IOException {
        return Files.writeString(directory.resolve(name), text);
    }

    private List<Path> copies() throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.filter(file -> file.getFileName().toString().contains(".edited-"))
                    .toList();
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
