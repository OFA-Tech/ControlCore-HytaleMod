package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.ports.config.SettingsFiles;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** SettingValues.json, WorldSettings.json and SettingPermissions.json carry a save version beside their entries. */
class VersionedSettingFilesTest {

    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    @TempDir
    private Path directory;

    private final RecordingLog log = new RecordingLog();

    private Path write(String name, String text) throws IOException {
        return Files.writeString(directory.resolve(name), text);
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What ControlCore 0.22.2 did with SettingValues.json and WorldSettings.json (JsonSettingStore.load there). */
    private static Map<String, String> read0222Values(Path file) throws IOException {
        Map<String, String> stored = GSON.fromJson(Files.readString(file), new TypeToken<Map<String, String>>() {});
        Map<String, String> values = new TreeMap<>();
        stored.forEach((key, value) -> {
            if (SettingId.parse(key).isSuccess() && value != null) {
                values.put(key, value);
            }
        });
        return values;
    }

    private static final class Entry0222 {
        private String view;
        private String edit;

        Entry0222(String view, String edit) {
            this.view = view;
            this.edit = edit;
        }
    }

    /** What ControlCore 0.22.2 did with SettingPermissions.json (JsonSettingPermissionStore.load there). */
    private static Map<String, SettingPermission> read0222Rules(Path file) throws IOException {
        Map<String, Entry0222> stored =
                GSON.fromJson(Files.readString(file), new TypeToken<Map<String, Entry0222>>() {});
        Map<String, SettingPermission> rules = new TreeMap<>();
        stored.forEach((target, entry) -> {
            if (entry == null || target.isBlank()) {
                return;
            }
            SettingPermission rule = SettingPermission.of(entry.view, entry.edit);
            if (!rule.isInherit()) {
                rules.put(target.strip().toLowerCase(Locale.ROOT), rule);
            }
        });
        return rules;
    }

    @Test
    void aValuesFileWithoutAVersionLoadsAsItIsAndGetsOneWhenItIsFirstWritten() throws IOException {
        Path file = write("SettingValues.json", "{\"controlcore:a\": \"1\", \"other\": [1, 2]}");

        JsonSettingStore store = new JsonSettingStore(file, log);

        assertThat(store.get(SettingId.of("controlcore:a"))).contains("1");
        assertThat(read(file)).doesNotContain("saveVersion");
        store.put(SettingId.of("controlcore:b"), "2");
        store.flush();
        assertThat(read(file)).contains("\"saveVersion\": 1", "\"controlcore:b\": \"2\"", "\"other\"");
        assertThat(new JsonSettingStore(file, log).all())
                .containsOnly(
                        Map.entry(SettingId.of("controlcore:a"), "1"), Map.entry(SettingId.of("controlcore:b"), "2"));
        assertThat(log.lines).noneMatch(line -> line.contains("saveVersion"));
    }

    @Test
    void aPermissionsFileWithoutAVersionLoadsAsItIsAndGetsOneWhenItIsFirstWritten() throws IOException {
        Path file = write("SettingPermissions.json", "{\"setting:homes:a\": {\"view\": \"everyone\"}}");

        JsonSettingPermissionStore store = new JsonSettingPermissionStore(file, log);

        assertThat(store.all()).containsOnlyKeys("setting:homes:a");
        assertThat(read(file)).doesNotContain("saveVersion");
        assertThat(store.put("mod:homes", SettingPermission.of("x.y"))).isTrue();
        assertThat(read(file)).contains("\"saveVersion\"", "\"version\": 1");
        assertThat(new JsonSettingPermissionStore(file, log).all()).containsOnlyKeys("setting:homes:a", "mod:homes");
        assertThat(store.unreadable()).isFalse();
        assertThat(log.lines).isEmpty();
    }

    @Test
    void versionedFilesAreStillReadByControlCore0222() throws IOException {
        Path values = write("SettingValues.json", "{\"controlcore:a\": \"1\"}");
        Path rules = write("SettingPermissions.json", "{\"setting:homes:a\": {\"view\": \"everyone\"}}");
        JsonSettingStore valueStore = new JsonSettingStore(values, log);
        valueStore.put(SettingId.of("controlcore:b"), "2");
        valueStore.flush();
        new JsonSettingPermissionStore(rules, log).put("mod:homes", SettingPermission.of("x.y"));

        assertThat(read(values)).contains("saveVersion");
        assertThat(read(rules)).contains("saveVersion");
        assertThat(read0222Values(values)).containsOnlyKeys("controlcore:a", "controlcore:b");
        assertThat(read0222Rules(rules)).containsOnlyKeys("setting:homes:a", "mod:homes");
    }

    @Test
    void aValuesFileFromANewerVersionIsNotReadAndNotWrittenOver() throws IOException {
        String text = "{\"saveVersion\": 2, \"controlcore:a\": \"s3cr3t\"}";
        Path file = write("SettingValues.json", text);

        JsonSettingStore store = new JsonSettingStore(file, log);
        store.put(SettingId.of("controlcore:b"), "other");
        store.flush();

        assertThat(store.get(SettingId.of("controlcore:a"))).isEmpty();
        assertThat(read(file)).isEqualTo(text);
        assertThat(store.problem()).isPresent();
        assertThat(new JsonSettingStore(file, log).problem()).isPresent();
        assertThat(directory.toFile().list()).containsExactly("SettingValues.json");
        assertThat(log.lines).isNotEmpty().noneMatch(line -> line.contains("s3cr3t"));
        assertThat(String.join("\n", log.lines)).contains("newer version", "2", "1");
    }

    @Test
    void aPermissionsFileFromANewerVersionLocksSettingsAndIsNotWrittenOver() throws IOException {
        String text = "{\"saveVersion\": {\"version\": 7}, \"setting:homes:a\": {\"view\": \"s3cr3t\"}}";
        Path file = write("SettingPermissions.json", text);

        JsonSettingPermissionStore store = new JsonSettingPermissionStore(file, log);

        assertThat(store.unreadable()).isTrue();
        assertThat(store.all()).isEmpty();
        assertThat(store.put("mod:homes", SettingPermission.of("x.y"))).isFalse();
        assertThat(read(file)).isEqualTo(text);
        assertThat(new JsonSettingPermissionStore(file, log).unreadable()).isTrue();
        assertThat(directory.toFile().list()).containsExactly("SettingPermissions.json");
        assertThat(log.lines).isNotEmpty().noneMatch(line -> line.contains("s3cr3t"));
        assertThat(String.join("\n", log.lines)).contains("newer version", "only admins");
    }

    @Test
    void theSameVersionAsTodayIsReadAndEitherShapeOfTheMarkerIsAccepted() throws IOException {
        Path values = write("SettingValues.json", "{\"saveVersion\": 1, \"controlcore:a\": \"1\"}");
        Path rules = write("SettingPermissions.json", "{\"saveVersion\": 1, \"setting:homes:a\": {\"view\": \"x.y\"}}");

        assertThat(new JsonSettingStore(values, log).get(SettingId.of("controlcore:a")))
                .contains("1");
        assertThat(new JsonSettingPermissionStore(rules, log).all()).containsOnlyKeys("setting:homes:a");
        assertThat(log.lines).isEmpty();
    }

    @Test
    void aVersionThatMeansNothingIsDamageAndTreatedAsSuch() throws IOException {
        for (String marker : new String[] {"\"two\"", "0", "-1", "1.5", "true", "null", "[]"}) {
            Path rules = write("SettingPermissions.json", "{\"saveVersion\": " + marker + "}");

            assertThat(new JsonSettingPermissionStore(rules, log).unreadable())
                    .as(marker)
                    .isTrue();
            assertThat(read(rules)).as(marker).isEqualTo("{\"saveVersion\": " + marker + "}");
        }
    }

    @Test
    void theSettingsCheckDoesNotTakeTheVersionForASettingOrARule() throws IOException {
        write("SettingValues.json", "{\"saveVersion\": 1, \"homes:a\": \"1\"}");
        write("SettingPermissions.json", "{\"saveVersion\": {\"version\": 1}, \"mod:homes\": {\"view\": \"x.y\"}}");
        var files = new JsonSettingsFiles(directory, Map.of(), ignored -> true);

        assertThat(files.entries(SettingsFiles.File.VALUES).entries())
                .extracting(SettingsFiles.Entry::key)
                .containsExactly("homes:a");
        assertThat(files.entries(SettingsFiles.File.PERMISSIONS).entries())
                .extracting(SettingsFiles.Entry::key)
                .containsExactly("mod:homes");
        write("SettingValues.json", "{\"saveVersion\": 2, \"homes:a\": \"1\"}");
        assertThat(files.entries(SettingsFiles.File.VALUES).entries()).isEmpty();
    }

    @Test
    void aFailedWriteLosesNothing() throws IOException {
        Path file = write("SettingValues.json", "{\"saveVersion\": 1, \"controlcore:a\": \"1\"}");
        String before = read(file);
        JsonSettingStore store = new JsonSettingStore(file, log);
        // A folder where the temporary file goes: the write cannot start.
        Path blocker = Files.createDirectory(directory.resolve("SettingValues.json.tmp"));

        store.put(SettingId.of("controlcore:b"), "2");
        store.flush();

        assertThat(read(file)).isEqualTo(before);
        assertThat(store.get(SettingId.of("controlcore:b"))).contains("2");
        Files.delete(blocker);
        store.flush();
        assertThat(read(file)).contains("\"controlcore:a\": \"1\"", "\"controlcore:b\": \"2\"", "saveVersion");
    }

    @Test
    void aFailedPermissionWriteKeepsTheFileAndTheOldRules() throws IOException {
        Path file = write(
                "SettingPermissions.json", "{\"saveVersion\": {\"version\": 1}, \"mod:homes\": {\"view\": \"x.y\"}}");
        String before = read(file);
        JsonSettingPermissionStore store = new JsonSettingPermissionStore(file, log);
        Files.createDirectory(directory.resolve("SettingPermissions.json.tmp"));

        assertThat(store.put("mod:other", SettingPermission.of("a.b"))).isFalse();

        assertThat(read(file)).isEqualTo(before);
        assertThat(store.all()).containsOnlyKeys("mod:homes");
    }
}
