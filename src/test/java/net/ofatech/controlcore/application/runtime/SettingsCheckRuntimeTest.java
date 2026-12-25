package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.model.PlayerInfo;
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
    void absentAndBrokenFilesSayNothingAndTheStartLogsACount() throws IOException {
        assertThat(check()).doesNotContain(".json");
        write("SettingValues.json", "{ broken");
        assertThat(check()).doesNotContain(".json");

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

    private void write(String name, String text) throws IOException {
        Files.writeString(directory.resolve(name), text);
    }

    private String check() {
        return run(admin);
    }

    private String run(PlayerInfo player) {
        return platform.commands
                .run("cc-settings-check", player, Map.of())
                .fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
    }
}
