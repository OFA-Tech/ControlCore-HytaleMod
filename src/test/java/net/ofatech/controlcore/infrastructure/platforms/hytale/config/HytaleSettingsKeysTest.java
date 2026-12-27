package net.ofatech.controlcore.infrastructure.platforms.hytale.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HytaleSettingsKeysTest {

    @org.junit.jupiter.api.io.TempDir
    private java.nio.file.Path directory;

    @Test
    void theCheckTakesForATrueFalseKeyWhatHytalesReaderTakes() throws java.io.IOException {
        var log = new net.ofatech.controlcore.fakes.RecordingLog();
        var bus = new net.ofatech.controlcore.application.event.DomainEventBus(log);
        var check = new net.ofatech.controlcore.application.settings.SettingsCheck(
                new net.ofatech.controlcore.infrastructure.persistence.JsonSettingsFiles(
                        directory, HytaleSettingsProvider.keys(), HytaleSettingsProvider::reads),
                new net.ofatech.controlcore.application.settings.SettingsRegistry(
                        new net.ofatech.controlcore.fakes.FakeSettingStore(),
                        new net.ofatech.controlcore.fakes.FakePlayerData(),
                        bus,
                        bus,
                        log,
                        new net.ofatech.controlcore.application.settings.ModNames(),
                        new net.ofatech.controlcore.fakes.FakePlayerContext(),
                        new net.ofatech.controlcore.fakes.FakePlayers(),
                        new net.ofatech.controlcore.fakes.FakeSettingLayers()),
                new net.ofatech.controlcore.fakes.FakeModCatalog(),
                new net.ofatech.controlcore.fakes.FakeScheduler(),
                log,
                java.util.List::of,
                new net.ofatech.controlcore.fakes.FakeSettingPermissionStore());
        var wrong = new java.util.LinkedHashMap<String, String>();

        for (String value : java.util.List.of("true", "false", "null", "1", "0", "TRUE", "True")) {
            String text = "{\"ControlPanelEnabled\": " + value + "}";
            java.nio.file.Files.writeString(directory.resolve("Settings.json"), text);
            boolean taken;
            try {
                ControlCoreConfig.CODEC.decodeJson(
                        com.hypixel.hytale.codec.util.RawJsonReader.fromBuffer(text.toCharArray()),
                        new com.hypixel.hytale.codec.ExtraInfo());
                taken = true;
            } catch (java.io.IOException | RuntimeException refused) {
                taken = false;
            }
            if (taken != (check.check().total() == 0)) {
                wrong.put(value, taken ? "Hytale takes it" : "Hytale refuses it");
            }
        }

        assertThat(wrong).isEmpty();
    }

    @Test
    void theKeysTheCheckKnowsAreTheCodecsOwn() {
        assertThat(HytaleSettingsProvider.keys())
                .containsKey("ControlPanelEnabled")
                .hasSize(ControlCoreConfig.CODEC.getEntries().size())
                .allSatisfy((key, type) -> assertThat(type.describe()).startsWith("boolean"));
    }
}
