package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.SettingsIssue;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.config.SettingsFiles;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingPermissionStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingStore;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingsFiles;
import net.ofatech.controlcore.infrastructure.platforms.hytale.config.HytaleSettingsProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsCheckReviewTest extends RuntimeTestBase {

    private static final List<String> OWN_FILES = List.of("SettingValues.json", "SettingPermissions.json");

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
    void aKeyWrittenTwiceAtTheTopIsItsOwnFinding() throws IOException {
        for (String name : OWN_FILES) {
            write(name, "{\"controlcore:twice\": null,\n\"controlcore:tw\\u0069ce\": 2}");

            assertThat(issues())
                    .filteredOn(issue -> issue.kind() == SettingsIssue.Kind.DUPLICATE_KEY)
                    .containsExactly(new SettingsIssue(
                            name,
                            2,
                            "controlcore:twice",
                            SettingsIssue.Kind.DUPLICATE_KEY,
                            java.util.Optional.empty()));
            assertThat(run()).contains(name + " line 2", "twice", "next start");
            Files.delete(directory.resolve(name));
        }
        write("SettingPermissions.json", "{\"mod:controlcore\": {\"view\": \"everyone\", \"view\": \"everyone\"}}");
        write("Settings.json", "{\"ControlPanelEnabled\": true, \"ControlPanelEnabled\": true}");

        assertThat(issues()).isEmpty();
    }

    @Test
    void anEmptyFileIsAFindingOnlyForThePermissions() throws IOException {
        for (String text : List.of("", "  \r\n ", "null", " null\n", "// nothing yet\n", "\uFEFF")) {
            for (String name : OWN_FILES) {
                write(name, text);

                // The permissions store takes such a file for damage and locks the settings.
                assertThat(issues())
                        .as(name + " [" + text + "]")
                        .hasSize(name.equals("SettingPermissions.json") ? 1 : 0);
                Files.delete(directory.resolve(name));
            }
        }
    }

    @Test
    void theCheckAndTheStoresAgreeOnWhatCannotBeRead() throws IOException {
        Map<String, byte[]> texts = new java.util.LinkedHashMap<>();
        for (String text : List.of(
                "",
                "  ",
                "null",
                "nul",
                "null x",
                "{\"a\":1,\"a\":2}",
                "{\"a\":null,\"a\":2}",
                "{\"a\":{\"b\":1,\"b\":2}}",
                "{// c\n\"a\": /* c */ 1}",
                "{a: {b: c}}",
                "{\"a\":1,}",
                "{\"a\":1} x",
                "{} {}",
                "[]",
                "7",
                "\uFEFF{\"a\":1}",
                "{\"a\":" + "[".repeat(200) + "]".repeat(200) + "}",
                "{\"a\":" + "[".repeat(5000) + "]".repeat(5000) + "}")) {
            texts.put(text.length() > 40 ? text.substring(0, 40) : text, text.getBytes(StandardCharsets.UTF_8));
        }
        texts.put("bad utf-8", new byte[] {'{', '"', 'a', '"', ':', '"', (byte) 0xff, '"', '}'});
        List<String> differ = new ArrayList<>();
        for (String name : OWN_FILES) {
            for (var text : texts.entrySet()) {
                Path file = directory.resolve(name);
                Files.write(file, text.getValue());
                var content = new JsonSettingsFiles(directory, Map.of(), ignored -> true)
                        .entries(
                                name.equals(OWN_FILES.get(0))
                                        ? SettingsFiles.File.VALUES
                                        : SettingsFiles.File.PERMISSIONS);
                boolean check = content.state() != SettingsFiles.State.READ
                        || content.entries().stream()
                                        .map(SettingsFiles.Entry::key)
                                        .distinct()
                                        .count()
                                < content.entries().size();
                // The settings store moves a file it refuses aside; the permission store leaves it and says so.
                boolean refused;
                if (name.equals(OWN_FILES.get(0))) {
                    new JsonSettingStore(file, new RecordingLog());
                    refused = !Files.exists(file);
                } else {
                    refused = new JsonSettingPermissionStore(file, new RecordingLog()).unreadable();
                }
                if (check != refused) {
                    differ.add(name + " [" + text.getKey() + "] check " + check + ", store " + refused);
                }
                try (var left = Files.list(directory)) {
                    for (Path path : left.toList()) {
                        Files.delete(path);
                    }
                }
            }
        }
        assertThat(differ).isEmpty();
    }

    @Test
    void settingsJsonIsUnreadableExactlyWhenHytaleDoesNotReadIt() {
        Map<String, Boolean> texts = new java.util.LinkedHashMap<>();
        texts.put("{\"ControlPanelEnabled\": true}", true);
        texts.put("{\"ControlPanelEnabled\": True,\r\n \"Other\": [1, {\"x\": null}]}\n", true);
        texts.put("{\"ControlPanelEnabled\": true} trailing", true);
        texts.put("{\"Other\": 1, \"Other\": 2}", true);
        texts.put("", false);
        texts.put("null", false);
        texts.put(" {}", false);
        texts.put("\n{}", false);
        texts.put("\uFEFF{}", false);
        texts.put("{\"ControlPanelEnabled\": /* c */ true}", false);
        texts.put("{\"Other\": // c\n 1}", false);
        texts.put("{Other: 1}", false);
        texts.put("{\"ControlPanelEnabled\": true,}", false);
        List<String> differ = new ArrayList<>();
        texts.forEach((text, read) -> {
            try {
                write("Settings.json", text);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            var content = new JsonSettingsFiles(directory, Map.of(), HytaleSettingsProvider::reads)
                    .entries(SettingsFiles.File.SETTINGS);
            if (content.state() == SettingsFiles.State.READ != read) {
                differ.add(text + " expected read " + read);
            }
        });
        assertThat(differ).isEmpty();
    }

    @Test
    void aLaterAskerGetsOneCheckThatStartsAfterTheRunningOne() throws IOException {
        platform.scheduler.holdApart = true;
        var api = ControlCoreApi.get().settingsCheck();
        var first = api.check();
        write("SettingValues.json", "{\"controlcore:new-finding\": 1}");
        var second = api.check();
        var third = api.check();

        assertThat(platform.scheduler.held).hasSize(1);
        platform.scheduler.held.get(0).run();
        assertThat(first).isDone();
        assertThat(second).isNotDone();
        assertThat(platform.scheduler.held).hasSize(2);
        write("SettingValues.json", "{\"controlcore:newer-finding\": 1}");
        platform.scheduler.held.get(1).run();

        assertThat(second.join().value()).extracting(SettingsIssue::key).containsExactly("controlcore:newer-finding");
        assertThat(third.join().value()).isEqualTo(second.join().value());
        assertThat(platform.scheduler.held).hasSize(2);
        var fourth = api.check();
        assertThat(platform.scheduler.held).hasSize(3);
        platform.scheduler.held.get(2).run();
        assertThat(fourth).isDone();
    }

    @Test
    void aRefusedThreadFailsThatAnswerOnlyAndTheNextOneRuns() {
        platform.scheduler.apartThrows = new OutOfMemoryError("no thread");
        var api = ControlCoreApi.get().settingsCheck();

        org.assertj.core.api.Assertions.catchThrowable(api::check);

        assertThat(api.check()).isCompleted();
    }

    @Test
    void aRightTakenAwayWhileTheCheckRunsGivesNoFindings() throws IOException {
        write("SettingValues.json", "{\"controlcore:secret-finding\": 1}");
        platform.scheduler.holdApart = true;
        var api = ControlCoreApi.get().settingsCheck().actingFor(admin.id()).check();
        var command = platform.commands
                .run("cc-settings-check", admin, Map.of())
                .value()
                .later()
                .orElseThrow()
                .toCompletableFuture();

        platform.deniedNodesFor.put(admin.id(), List.of("admin", "settings"));
        for (int i = 0; i < platform.scheduler.held.size(); i++) {
            platform.scheduler.held.get(i).run();
        }

        assertThat(api.join().isFailure()).isTrue();
        assertThat(command.join()).contains("Only admins").doesNotContain("secret-finding");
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
                .value()
                .later()
                .orElseThrow()
                .toCompletableFuture()
                .join();
    }
}
