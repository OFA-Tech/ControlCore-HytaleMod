package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.SettingsCheckApi;
import net.ofatech.controlcore.api.SettingsIssue;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** An admin is told what ControlCore does not understand in the files they edit, and nothing in them changes. */
class SettingsCheckRuntimeTest extends RuntimeTestBase {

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
    void anUnknownKeyIsNamedWithItsLineAndAHintAndTheFilesStayAsTheyWere() throws IOException {
        String settings = "{\n  \"ControlPanelEnabeld\": true\n}\n";
        String values =
                "{\n  \"controlcore:teleport-wiat\": \"3\",\n\n  \"controlcore:teleport-wait\": \"soon-secret\"\n}\n";
        write("Settings.json", settings);
        write("SettingValues.json", values);

        String answer = check();

        assertThat(answer)
                .contains("Settings.json", "2", "ControlPanelEnabeld", "ControlPanelEnabled")
                .contains("SettingValues.json", "controlcore:teleport-wiat", "controlcore:teleport-wait")
                .doesNotContain("secret");
        assertThat(answer.lines().filter(line -> line.startsWith("SettingValues.json")))
                .extracting(line -> line.replaceAll("^\\D*(\\d+).*", "$1"))
                .containsExactly("2", "4");
        assertThat(Files.readString(directory.resolve("Settings.json"))).isEqualTo(settings);
        assertThat(Files.readString(directory.resolve("SettingValues.json"))).isEqualTo(values);
    }

    @Test
    void aRemovedModsKeysAreLeftAloneButASlipInAModsNameGetsAHint() throws IOException {
        write("SettingValues.json", "{\"gonemod:speed\": \"3\", \"contrlcore:teleport-wait\": \"3\"}");

        assertThat(check()).doesNotContain("gonemod").contains("contrlcore:teleport-wait", "controlcore:teleport-wait");
    }

    @Test
    void textThatIsNoKeyIsOnlyShownByItsLine() throws IOException {
        write("SettingValues.json", "{\n\"hunter2 password\": \"x\"\n}");
        write("Settings.json", "{\"ControlPanelEnabled\": \"true\"}");

        assertThat(check()).contains("SettingValues.json", "Settings.json").doesNotContain("hunter2");
    }

    @Test
    void absentFilesSayNothingBrokenOnesAreSaidAndTheStartLogsACount() throws IOException {
        assertThat(check()).doesNotContain(".json");
        write("SettingValues.json", "{ broken");
        assertThat(check()).contains("SettingValues.json could not be checked").doesNotContain("broken");

        write("SettingValues.json", "{\"controlcore:nothing-like-it\": 1}");
        platform.scheduler.runAll();

        assertThat(platform.log.lines)
                .filteredOn(line -> line.contains("cc-settings-check"))
                .hasSize(1);
    }

    @Test
    void onlyAnAdminMayAsk() {
        PlayerInfo bob = platform.players.join("Bob");
        platform.deniedNodesFor.put(bob.id(), List.of("admin", "settings"));

        assertThat(run(bob)).startsWith("refused");
    }

    @Test
    void permissionRulesThatDoNothingAreNamedWithAWarningAndTheFileStaysAsItWas() throws IOException {
        String rules = """
                {
                  "setting:controlcore:teleport-wiat": {"view": "secret.node"},
                  "controlcore:teleport-wait": {"view": "a.b"},
                  "setting:controlcore:teleport-wait": {"veiw": "secret.node", "edit": "two secret words"},
                  "mod:contrlcore": {"view": "everyone"},
                  "category:no-such-group": {"view": "everyone"},
                  "mod:controlcore": "secret.node",
                  "setting:gonemod:speed": {"view": "a.b"},
                  "mod:gonemod": {"view": "a.b"},
                  "category:two secret words": {"view": "a.b"},
                  "setting:controlcore:teleport-countdown": null
                }
                """;
        write("SettingPermissions.json", rules);

        String answer = check();

        assertThat(answer)
                .contains("setting:controlcore:teleport-wiat", "setting:controlcore:teleport-wait?")
                .contains("setting:controlcore:teleport-wait veiw", "view?")
                .contains("setting:controlcore:teleport-wait edit")
                .contains("mod:contrlcore", "mod:controlcore?")
                .contains("category:no-such-group", "less protected", "only admins")
                .doesNotContain("secret", "gonemod");
        assertThat(answer.lines())
                .filteredOn(line -> line.startsWith("SettingPermissions.json"))
                .hasSize(8)
                // No hint: the rule that was meant is in the file already.
                .anySatisfy(line -> assertThat(line).contains("teleport-wiat").doesNotContain("Did you mean"));
        assertThat(Files.readString(directory.resolve("SettingPermissions.json")))
                .isEqualTo(rules);
    }

    @Test
    void aMisspelledRuleGetsTheNameOfTheSettingItMissed() throws IOException {
        write("SettingPermissions.json", "{\"setting:controlcore:teleport-wiat\": {\"view\": \"a.b\"}}");

        assertThat(check()).contains("Did you mean setting:controlcore:teleport-wait?");
    }

    @Test
    void permissionRulesThatWorkSayNothing() throws IOException {
        write(
                "SettingPermissions.json",
                "{\"setting:controlcore:teleport-wait\": {\"view\": \"a.b\", \"edit\": [\"everyone\"]},"
                        + " \"Mod:ControlCore\": {\"view\": null}}");

        assertThat(check()).doesNotContain(".json");
    }

    @Test
    void healthShowsTheLastResultAndItsButtonChecksAgain() throws IOException {
        assertThat(health()).contains("Not checked yet");
        write("SettingValues.json", "{\"controlcore:teleport-wiat\": \"3\"}");
        platform.scheduler.runAll();
        assertThat(health()).contains("controlcore:teleport-wiat", "stop the server");

        write("SettingValues.json", "{}");
        assertThat(health()).contains("controlcore:teleport-wiat");
        platform.commands.run("cc-hub", admin, Map.of());
        assertThat(platform.controlPanel
                        .lastContent
                        .diagnostics()
                        .orElseThrow()
                        .act("settings.check")
                        .isSuccess())
                .isTrue();

        assertThat(health()).contains("No unknown keys");
    }

    @Test
    void aModGetsTheFindingsWithoutValuesAndAPlayerOnlyAsAnAdmin() throws IOException {
        write("SettingValues.json", "{\n\"controlcore:teleport-wait\": \"soon-secret\"\n}");
        PlayerInfo bob = platform.players.join("Bob");
        platform.deniedNodesFor.put(bob.id(), List.of("admin", "settings"));
        SettingsCheckApi api = ControlCoreApi.get().settingsCheck();

        platform.scheduler.holdApart = true;
        var waiting = api.check();
        assertThat(waiting).isNotDone();
        platform.scheduler.holdApart = false;
        platform.scheduler.held.forEach(Runnable::run);
        assertThat(waiting).isDone();

        assertThat(api.check().join().value())
                .containsExactly(new SettingsIssue(
                        "SettingValues.json",
                        2,
                        "controlcore:teleport-wait",
                        SettingsIssue.Kind.WRONG_VALUE,
                        Optional.empty()));
        assertThat(api.actingFor(admin.id()).check().join().isSuccess()).isTrue();
        assertThat(api.actingFor(bob.id()).check().join().isFailure()).isTrue();
    }

    @Test
    void healthDoesNotCutOffAPermissionWarning() throws IOException {
        write("SettingPermissions.json", "{\"setting:controlcore:teleport-wait\": {\"veiw\": \"a.b\"}}");
        platform.scheduler.runAll();

        List<String> values = ControlCoreApi.get().health().sections().stream()
                .flatMap(section -> section.lines().stream())
                .map(line -> line.value())
                .toList();
        // The page shows at most 150 characters of a value.
        assertThat(values).allSatisfy(value -> assertThat(value).hasSizeLessThanOrEqualTo(150));
        assertThat(values).anySatisfy(value -> assertThat(value).contains("less protected"));
    }

    @Test
    void permissionsThatCouldNotBeLoadedAtStartAreOneFindingThatPointsToSaves() {
        Path file = directory.resolve("SettingPermissions.json");
        platform.ownFileProblems.add(new OwnFiles.Problem(file, Optional.of(directory.resolve("moved-aside"))));

        assertThat(ControlCoreApi.get().settingsCheck().check().join().value())
                .containsExactly(new SettingsIssue(
                        "SettingPermissions.json", 0, "", SettingsIssue.Kind.UNREADABLE_FILE, Optional.empty()));
        assertThat(check().lines().filter(line -> line.startsWith("SettingPermissions.json")))
                .singleElement()
                .asString()
                .contains("could not be read at start", "default permissions", "/cc-saves");
    }

    @Test
    void aPermissionsFileThatCannotBeReadNowIsReportedAndKept() throws IOException {
        for (String broken : List.of("{ \"secret\": ", "[\"secret\"]", "{} secret")) {
            write("SettingPermissions.json", broken);

            assertThat(check())
                    .contains("SettingPermissions.json cannot be read", "before the next start")
                    .doesNotContain("secret");
            assertThat(Files.readString(directory.resolve("SettingPermissions.json")))
                    .isEqualTo(broken);
        }
    }

    private String health() {
        return ControlCoreApi.get().health().sections().stream()
                .flatMap(section -> section.lines().stream())
                .map(line -> line.label() + ": " + line.value())
                .collect(Collectors.joining("\n"));
    }

    private void write(String name, String text) throws IOException {
        Files.writeString(directory.resolve(name), text);
    }

    private String check() {
        return run(admin);
    }

    private String run(PlayerInfo player) {
        return platform.commands
                .run("cc-settings-check", player, Map.of())
                .fold(
                        reply -> reply.later()
                                .map(later -> later.toCompletableFuture().join())
                                .orElse(reply.text().orElse("")),
                        error -> "refused: " + error.code());
    }
}
