package net.ofatech.controlcore.application.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class SettingsCheckHintTest {

    @org.junit.jupiter.api.io.TempDir
    private java.nio.file.Path directory;

    @Test
    void aFileFullOfNearMissesLooksForHintsOnlyForWhatIsKept() throws java.io.IOException {
        var log = new net.ofatech.controlcore.fakes.RecordingLog();
        var bus = new net.ofatech.controlcore.application.event.DomainEventBus(log);
        var registry = new SettingsRegistry(
                new net.ofatech.controlcore.fakes.FakeSettingStore(),
                new net.ofatech.controlcore.fakes.FakePlayerData(),
                bus,
                bus,
                log,
                new ModNames());
        for (int i = 0; i < 20; i++) {
            registry.register(net.ofatech.controlcore.domain.model.settings.SettingDefinition.server(
                    "homes",
                    "teleport-wait-" + i,
                    net.ofatech.controlcore.domain.model.settings.SettingType.bool(),
                    true));
        }
        StringBuilder text = new StringBuilder("{");
        int count = 0;
        while (text.length() < 1_000_000) {
            text.append(count == 0 ? "" : ",")
                    .append("\"homes:teleport-wiat-")
                    .append(count++)
                    .append("\":1");
        }
        java.nio.file.Files.writeString(directory.resolve("SettingValues.json"), text.append('}'));
        var check = new SettingsCheck(
                new net.ofatech.controlcore.infrastructure.persistence.JsonSettingsFiles(
                        directory, java.util.Map.of(), ignored -> true),
                registry,
                new net.ofatech.controlcore.fakes.FakeModCatalog(),
                new net.ofatech.controlcore.fakes.FakeScheduler(),
                log,
                java.util.List::of,
                new net.ofatech.controlcore.fakes.FakeSettingPermissionStore());

        var found = check.check();

        assertThat(found.total()).isEqualTo(count);
        assertThat(found.issues()).hasSize(100);
        assertThat(check.hintSearches()).isBetween(1L, 100L);
    }

    @Test
    void aHintNeedsOneClosestKeyWithinTwoSlipsAndAQuarterOfTheLength() {
        assertThat(SettingsCheck.closest("wiat", Set.of("wait"))).contains("wait");
        assertThat(SettingsCheck.closest("wat", Set.of("wait"))).isEmpty();
        assertThat(SettingsCheck.closest("teleport-wxyt", Set.of("teleport-wait")))
                .contains("teleport-wait");
        assertThat(SettingsCheck.closest("teleport-xyzt", Set.of("teleport-wait")))
                .isEmpty();
        assertThat(SettingsCheck.closest("limit-c", Set.of("limit-a", "limit-b")))
                .isEmpty();
    }

    @Test
    void aKeyOfAMillionLettersCostsNoTable() {
        java.util.Set<String> candidates = java.util.stream.IntStream.range(0, 200)
                .mapToObj(i -> "teleport-wait-" + i)
                .collect(java.util.stream.Collectors.toSet());

        org.junit.jupiter.api.Assertions.assertTimeout(
                java.time.Duration.ofSeconds(1),
                () -> assertThat(SettingsCheck.closest("a".repeat(1_000_000), candidates))
                        .isEmpty());
    }
}
