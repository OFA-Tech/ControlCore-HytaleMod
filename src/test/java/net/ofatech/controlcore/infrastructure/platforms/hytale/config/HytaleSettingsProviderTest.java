package net.ofatech.controlcore.infrastructure.platforms.hytale.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HytaleSettingsProviderTest {

    @TempDir
    Path folder;

    private final RecordingLog log = new RecordingLog();

    @Test
    void aFileThatExistsIsNeverRewritten() throws IOException {
        Path file = folder.resolve("Settings.json");
        String written = "{\"ControlPanelEnabled\": false, \"ControlPanelEnabeld\": true}";
        Files.writeString(file, written);

        assertThat(new HytaleSettingsProvider(folder, log).current().controlPanelEnabled())
                .isFalse();
        new HytaleSettingsProvider(folder, log);

        assertThat(Files.readString(file)).isEqualTo(written);
    }

    @Test
    void aMissingFileIsWrittenWithTheDefaults() throws IOException {
        new HytaleSettingsProvider(folder, log);

        assertThat(Files.readString(folder.resolve("Settings.json"))).contains("ControlPanelEnabled");
    }

    @Test
    void aFileThatCantBeReadIsLeftAlone() throws IOException {
        Path file = folder.resolve("Settings.json");
        Files.writeString(file, "{ broken");

        assertThat(new HytaleSettingsProvider(folder, log).current().controlPanelEnabled())
                .isTrue();
        assertThat(Files.readString(file)).isEqualTo("{ broken");
    }
}
