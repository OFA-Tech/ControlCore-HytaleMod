package net.ofatech.controlcore.application.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.SettingsFiles;
import net.ofatech.controlcore.fakes.FakeModCatalog;
import net.ofatech.controlcore.fakes.FakePlayerContext;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.FakePlayers;
import net.ofatech.controlcore.fakes.FakeScheduler;
import net.ofatech.controlcore.fakes.FakeSettingLayers;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingsFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
                new ModNames(),
                new net.ofatech.controlcore.fakes.FakePlayerContext(),
                new net.ofatech.controlcore.fakes.FakePlayers(),
                new net.ofatech.controlcore.fakes.FakeSettingLayers());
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

    static class SettingsCheckSecondReviewTest {

        @TempDir
        private Path directory;

        private final RecordingLog log = new RecordingLog();
        private final FakeModCatalog mods = new FakeModCatalog();
        private final FakeScheduler scheduler = new FakeScheduler();

        private SettingsCheck check(OwnFiles ownFiles) {
            var bus = new DomainEventBus(log);
            var registry = new SettingsRegistry(
                    new FakeSettingStore(),
                    new FakePlayerData(),
                    bus,
                    bus,
                    log,
                    new ModNames(),
                    new FakePlayerContext(),
                    new FakePlayers(),
                    new FakeSettingLayers());
            registry.register(SettingDefinition.server("homes", "wait", SettingType.bool(), true));
            return new SettingsCheck(
                    new JsonSettingsFiles(directory, Map.of(), ignored -> true),
                    registry,
                    mods,
                    scheduler,
                    log,
                    ownFiles,
                    new net.ofatech.controlcore.fakes.FakeSettingPermissionStore());
        }

        @Test
        void theModListIsAskedForOnceForAWholeCheck() throws IOException {
            StringBuilder values = new StringBuilder("{");
            StringBuilder rules = new StringBuilder("{");
            for (int i = 0; i < 200; i++) {
                values.append(i == 0 ? "" : ",").append("\"gonemod:key-" + i + "\":1");
                rules.append(i == 0 ? "" : ",").append("\"setting:gonemod:key-" + i + "\":{},\"mod:gone" + i + "\":{}");
            }
            Files.writeString(directory.resolve("SettingValues.json"), values.append('}'));
            Files.writeString(directory.resolve("SettingPermissions.json"), rules.append('}'));

            check(List::of).check();

            assertThat(mods.listed).isEqualTo(1);
        }

        @Test
        void aSlipInANameIsLookedForOncePerName() throws IOException {
            Files.writeString(directory.resolve("SettingValues.json"), "{\"homse:a\":1,\"homse:b\":1,\"homse:c\":1}");
            var check = check(List::of);

            assertThat(check.check().total()).isEqualTo(3);
            assertThat(check.nameSearches()).isEqualTo(1);
        }

        @Test
        void aValuesFileMovedAsideAtStartIsNotReportedAsFine() {
            var check = check(() -> List.of(new OwnFiles.Problem(
                    directory.resolve("SettingValues.json"),
                    Optional.of(directory.resolve("SettingValues.json.broken")))));

            assertThat(check.check().issues()).singleElement().satisfies(issue -> {
                assertThat(issue.file()).isEqualTo(SettingsFiles.File.VALUES);
                assertThat(issue.wholeFile()).isTrue();
            });
        }

        @Test
        void aCatalogThatThrowsCostsOnlyTheFilesThatNeedIt() throws IOException {
            mods.listThrows = new IllegalStateException("secret");
            Files.writeString(directory.resolve("Settings.json"), "{\"Nothing\": true}");
            Files.writeString(directory.resolve("SettingValues.json"), "{\"gonemod:a\": 1}");

            assertThat(check(List::of).check().issues())
                    .extracting(SettingsCheck.Issue::file, SettingsCheck.Issue::expected)
                    .containsExactlyInAnyOrder(
                            org.assertj.core.api.Assertions.tuple(SettingsFiles.File.VALUES, "failed"),
                            org.assertj.core.api.Assertions.tuple(SettingsFiles.File.SETTINGS, ""));
        }

        @Test
        void theRunningChecksAskerIsAnsweredWhenTheQueuedOneCannotStart() {
            var check = check(List::of);
            scheduler.holdApart = true;
            var first = check.checkLater();
            var second = check.checkLater();

            scheduler.apartThrows = new OutOfMemoryError("no thread");
            scheduler.held.removeFirst().run();

            assertThat(first).isCompletedWithValueMatching(found -> found.total() == 0);
            assertThat(second).isCompletedExceptionally();
        }
    }
}
