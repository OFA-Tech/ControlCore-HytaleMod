package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.SettingsIssue;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.config.SettingsFiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The check reads what the stores read, and never says "nothing" about a file it could not read. */
class SettingsCheckFilesTest extends RuntimeTestBase {

    @TempDir
    private Path directory;

    private PlayerInfo admin;

    @BeforeEach
    void start() {
        platform.settingsDirectory = directory;
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
    }

    @Test
    void whatTheStoresAcceptIsCheckedWithTheRightLines() throws IOException {
        String text = "\uFEFF// a comment\r\n"
                + "{\r\n"
                + "  /* over\r\n"
                + "     lines */\r\n"
                + "  # another\r\n"
                + "  unquoted_slip: 1,\r\n"
                + "  \"controlcore:escaped\\u002dkey\": 1,\r\n"
                + "  \"controlcore:twice\": 1,\r\n"
                + "  \"controlcore:twice\": {\"controlcore:twice\": 1}\r\n"
                + "}\r\n";
        for (String name : List.of("SettingValues.json", "SettingPermissions.json")) {
            write(name, text);

            assertThat(issues())
                    .filteredOn(issue -> issue.file().equals(name))
                    .noneMatch(issue -> issue.kind() == SettingsIssue.Kind.UNREADABLE_FILE)
                    .extracting(SettingsIssue::line)
                    .contains(7, 8, 9);
            assertThat(Files.readAllBytes(directory.resolve(name))).isEqualTo(text.getBytes(StandardCharsets.UTF_8));
            Files.delete(directory.resolve(name));
        }
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    void aFileThatCannotBeCheckedIsSaidAndNeverCountsAsClean() throws IOException {
        Map<String, String> broken = Map.of(
                "Settings.json", "{\n// Hytale does not take comments\n\"ControlPanelEnabled\": true}",
                "SettingValues.json", "{\"controlcore:teleport-wait\": \"3\", secret",
                "SettingPermissions.json", "{} secret");
        for (var file : broken.entrySet()) {
            write(file.getKey(), file.getValue());

            assertThat(issues())
                    .containsExactly(new SettingsIssue(
                            file.getKey(), 0, "", SettingsIssue.Kind.UNREADABLE_FILE, java.util.Optional.empty()));
            assertThat(run()).contains(file.getKey()).doesNotContain("No unknown keys", "secret");
            Files.delete(directory.resolve(file.getKey()));
        }
        assertThat(run()).contains("No unknown keys");
    }

    @Test
    void aVeryLargeFileIsSkippedAndSaid() throws IOException {
        write("SettingValues.json", "{}" + " ".repeat(2_000_000));

        assertThat(issues())
                .singleElement()
                .extracting(SettingsIssue::kind)
                .isEqualTo(SettingsIssue.Kind.UNREADABLE_FILE);
        assertThat(run()).contains("SettingValues.json", "too large");
    }

    @Test
    void manyFindingsAreCountedExactlyAndOnlySomeAreKept() throws IOException {
        StringBuilder text = new StringBuilder("{");
        for (int i = 0; i < 500; i++) {
            text.append(i == 0 ? "" : ",")
                    .append("\"controlcore:unknown-")
                    .append(i)
                    .append("\": 1");
        }
        write("SettingValues.json", text.append('}').toString());

        assertThat(issues()).hasSize(100);
        assertThat(run()).contains("470 more");
    }

    @Test
    void oneFileThatThrowsLeavesTheOthersChecked() throws IOException {
        write("SettingValues.json", "{\"controlcore:nothing-like-it\": 1}");
        platform.beforeSettingsRead = file -> {
            if (file == SettingsFiles.File.SETTINGS) {
                throw new AssertionError("secret");
            }
        };

        assertThat(issues()).extracting(SettingsIssue::file).containsExactly("Settings.json", "SettingValues.json");
        assertThat(platform.log.lines).noneMatch(line -> line.contains("secret"));
    }

    @Test
    void repeatedRequestsShareOneRunningCheck() {
        platform.scheduler.holdApart = true;

        var first = ControlCoreApi.get().settingsCheck().check();
        var second = ControlCoreApi.get().settingsCheck().check();

        assertThat(platform.scheduler.held).hasSize(1);
        platform.scheduler.held.forEach(Runnable::run);
        assertThat(first).isDone();
        assertThat(second).isDone();
    }

    @Test
    void anOlderCheckThatEndsLateDoesNotReplaceANewerOne() throws IOException {
        write("SettingValues.json", "{\"controlcore:old-finding\": 1}");
        platform.beforeSettingsRead = file -> {
            if (file == SettingsFiles.File.PERMISSIONS) {
                // Between the older check's reads and its end, a whole newer one runs.
                platform.beforeSettingsRead = other -> {};
                try {
                    write("SettingValues.json", "{}");
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
                run();
            }
        };

        run();

        assertThat(ControlCoreApi.get().health().sections().stream()
                        .flatMap(section -> section.lines().stream())
                        .map(line -> line.value()))
                .noneMatch(value -> value.contains("old-finding"))
                .anyMatch(value -> value.contains("No unknown keys"));
    }

    private void write(String name, String text) throws IOException {
        Files.writeString(directory.resolve(name), text);
    }

    private List<SettingsIssue> issues() {
        return ControlCoreApi.get().settingsCheck().check().join().value();
    }

    private String run() {
        return platform.commands
                .run("cc-settings-check", admin, Map.of())
                .fold(
                        reply -> reply.later()
                                .map(later -> later.toCompletableFuture().join())
                                .orElse(reply.text().orElse("")),
                        error -> "refused: " + error.code());
    }
}
