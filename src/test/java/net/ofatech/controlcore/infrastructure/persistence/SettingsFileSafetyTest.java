package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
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

        assertThat(log.lines).hasSize(5).noneMatch(line -> line.contains("s3cr3t") || line.contains("90817263"));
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
        assertThat(log.lines)
                .hasSize(2)
                .noneMatch(line -> line.contains("by-hand"))
                .allMatch(line -> line.startsWith("WARN ") && line.contains("is kept as SettingValues.json.edited-"));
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
    void aPermissionsFileThatNeverExistedLocksNothingAndARepairedOneOpensAgain() throws IOException {
        Path missing = directory.resolve("Fresh.json");
        assertThat(new JsonSettingPermissionStore(missing, log).unreadable()).isFalse();

        for (String damage : List.of("{ broken", "", "null", "[]")) {
            Path file = write("Repaired.json", damage);
            assertThat(new JsonSettingPermissionStore(file, log).unreadable())
                    .as(damage)
                    .isTrue();
            write("Repaired.json", "{}");
            assertThat(new JsonSettingPermissionStore(file, log).unreadable())
                    .as(damage)
                    .isFalse();
        }
    }

    @Test
    void aDamagedPermissionsFileIsKeptAndReportedAndALockedOneIsLeftAlone() throws IOException {
        Path damaged = write("Damaged.json", "{ broken");
        JsonSettingPermissionStore store = new JsonSettingPermissionStore(damaged, log);
        assertThat(store.all()).isEmpty();
        assertThat(store.problem()).isPresent();
        // Left in place, so the next start is locked too.
        assertThat(damaged).hasContent("{ broken");

        Path locked = Files.createDirectories(directory.resolve("Locked.json"));
        JsonSettingPermissionStore unopened = new JsonSettingPermissionStore(locked, log);
        assertThat(unopened.put("controlcore:a", SettingPermission.of("a.view", null)))
                .isFalse();
        assertThat(unopened.problem()).isPresent();
        assertThat(locked).isDirectory();
    }

    @Test
    void aListWithOneTextIsReadAsThatText() throws IOException {
        Path file = write("SettingPermissions.json", "{\"setting:controlcore:a\": {\"view\": [\"a.view\"]}}");

        assertThat(new JsonSettingPermissionStore(file, log).all())
                .containsEntry("setting:controlcore:a", SettingPermission.of("a.view", null));
        assertThat(log.lines).isEmpty();
    }

    @Test
    void aRuleThatCannotBeReadIsForAdminsOnlyAndStaysInTheFile() throws IOException {
        String admins = "ofatech.controlcore.settings";
        Path file = write("SettingPermissions.json", """
                {"setting:controlcore:a": "s3cr3t-text",
                 "setting:controlcore:b": {"view": {"x": "s3cr3t-object"}, "edit": "b.edit"},
                 "setting:controlcore:c": {"edit": "two words"}}
                """);
        JsonSettingPermissionStore store = new JsonSettingPermissionStore(file, log);

        assertThat(store.all())
                .containsEntry("setting:controlcore:a", SettingPermission.of(admins))
                .containsEntry("setting:controlcore:b", SettingPermission.of(admins))
                .containsEntry("setting:controlcore:c", SettingPermission.of(null, admins));
        assertThat(log.lines)
                .hasSize(3)
                .allMatch(line -> line.contains("only admins"))
                .noneMatch(line -> line.contains("s3cr3t") || line.contains("two words"));

        assertThat(store.put("setting:controlcore:d", SettingPermission.of("d.view", "b.other")))
                .isTrue();
        assertThat(read(file)).contains("s3cr3t-text", "s3cr3t-object", "two words", "b.other");
    }

    @Test
    void theSameHandEditIsCopiedOnlyOnce() throws IOException {
        Path file = write("SettingValues.json", "{}");
        JsonSettingStore store = new JsonSettingStore(file, log);

        Files.writeString(file, "{\"controlcore:a\": \"by-hand\"}");
        save(store, "2");
        Files.writeString(file, "{\"controlcore:a\": \"by-hand\"}");
        save(store, "3");

        assertThat(copies()).hasSize(1);
        assertThat(read(file)).contains("\"3\"");
        assertThat(log.lines)
                .hasSize(2)
                .allMatch(line -> line.startsWith("WARN ") && line.contains("kept as SettingValues.json.edited-"));
    }

    @Test
    void aCopyThatFailsIsSaidOnceAndTheValueIsSavedWhenCopyingWorksAgain() throws IOException {
        Path file = write("SettingValues.json", "{}");
        JsonSettingStore store = new JsonSettingStore(file, log);

        // A folder where the file was cannot be read, so it cannot be copied.
        Files.delete(file);
        Files.createDirectory(file);
        save(store, "2");
        store.flush();
        store.flush();
        assertThat(log.lines).filteredOn(line -> line.startsWith("ERROR")).hasSize(1);
        assertThat(store.get(SettingId.of("controlcore:a"))).contains("2");

        Files.delete(file);
        Files.writeString(file, "{\"controlcore:a\": \"by-hand\"}");
        store.flush();
        assertThat(read(file)).contains("\"2\"");
        assertThat(copies()).hasSize(1);

        Files.delete(file);
        Files.createDirectory(file);
        save(store, "3");
        assertThat(log.lines).filteredOn(line -> line.startsWith("ERROR")).hasSize(2);
        Files.delete(file);
    }

    @Test
    void replacingASnapshotKeepsNoCopy() throws IOException {
        JsonSnapshotStore store = new JsonSnapshotStore(directory, log);
        Snapshot snapshot = new Snapshot(
                "one",
                Instant.EPOCH,
                "",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                false);

        assertThat(store.save(snapshot).isSuccess()).isTrue();
        assertThat(store.save(snapshot.asProfile(true)).isSuccess()).isTrue();

        assertThat(copies()).isEmpty();
        assertThat(log.lines).isEmpty();
    }

    @Test
    void namesNoVersionOfOursKnowsStayInPlayerData() throws IOException {
        String id = "00000000-0000-0000-0000-000000000001";
        Path file = write("players.json", "{\"" + id + "\": {\"from.the.future\": \"kept\"}}");
        JsonPlayerDataStore store = new JsonPlayerDataStore(file, log);

        store.put(PlayerId.of(UUID.fromString(id)), "a", "1");
        store.flush();

        assertThat(read(file)).contains("from.the.future", "kept");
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

    @Test
    void aSecondDifferentHandEditGetsItsOwnCopy() throws IOException {
        Path file = write("SettingValues.json", "{}");
        JsonSettingStore store = new JsonSettingStore(file, log);

        write("SettingValues.json", "{\"controlcore:a\": \"first\"}");
        save(store, "1");
        write("SettingValues.json", "{\"controlcore:a\": \"second\"}");
        save(store, "2");

        assertThat(copies())
                .extracting(SettingsFileSafetyTest::read)
                .hasSize(2)
                .anyMatch(text -> text.contains("first"))
                .anyMatch(text -> text.contains("second"));
    }

    @Test
    void onlyTheTenNewestCopiesOfAFileAreKept() throws IOException {
        Path file = write("SettingValues.json", "{}");
        JsonSettingStore store = new JsonSettingStore(file, log);
        for (int n = 1; n <= 11; n++) {
            write("SettingValues.json.edited-" + n, "old " + n);
        }
        write("SettingValues.json.edited-11-1", "old 11-1");
        List<Path> notOurs = List.of(
                write("SettingValues.json.edited-1.bak", "mine"),
                write("SettingValues.json.edited-", "mine"),
                write("SettingValues.json.edited-before-update", "mine"),
                write("Other.json.edited-1", "mine"));

        write("SettingValues.json", "{\"controlcore:a\": \"by-hand\"}");
        save(store, "1");

        assertThat(notOurs).allMatch(Files::exists);
        List<String> kept = copies().stream()
                .filter(copy -> !notOurs.contains(copy))
                .map(copy -> copy.getFileName().toString().replace("SettingValues.json.edited-", ""))
                .toList();
        assertThat(kept).hasSize(10).contains("4", "11", "11-1").doesNotContain("1", "2", "3");
    }

    @Test
    void aCopyThatCannotBeDeletedIsSaidOnceAndStopsNothing() throws IOException {
        Path file = write("SettingValues.json", "{}");
        JsonSettingStore store = new JsonSettingStore(file, log);
        // A folder with something in it cannot be deleted as a file.
        Path stuck = Files.createDirectory(directory.resolve("SettingValues.json.edited-1"));
        write("SettingValues.json.edited-1/inside", "x");
        for (int n = 2; n <= 10; n++) {
            write("SettingValues.json.edited-" + n, "old " + n);
        }

        for (String edit : List.of("first", "second")) {
            write("SettingValues.json", "{\"controlcore:b\": \"" + edit + "\"}");
            save(store, edit);
            assertThat(read(file)).contains("controlcore:a");
        }

        assertThat(stuck).exists();
        assertThat(log.lines).filteredOn(line -> line.contains("delete")).hasSize(1);
        assertThat(directory.resolve("SettingValues.json.edited-2")).doesNotExist();
    }
}
