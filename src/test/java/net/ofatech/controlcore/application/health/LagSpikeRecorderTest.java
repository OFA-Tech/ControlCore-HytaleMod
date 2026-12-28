package net.ofatech.controlcore.application.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.health.LagSpike;
import net.ofatech.controlcore.domain.ports.system.LagSpikeStore;
import net.ofatech.controlcore.domain.ports.system.ServerHealth.WorldHealth;
import net.ofatech.controlcore.fakes.FakeClock;
import net.ofatech.controlcore.fakes.FakePlayers;
import net.ofatech.controlcore.fakes.FakeServerHealth;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.infrastructure.persistence.JsonLagSpikeStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class LagSpikeRecorderTest {

    @TempDir
    Path folder;

    @Test
    void fiveLaggingSamplesGiveOneSpikeInSpikesAndEverySave() {
        var platform = new Platform();
        platform.lag();
        for (int i = 0; i < 5; i++) {
            platform.recorder.run();
            platform.advance();
            assertThat(platform.saved()).hasSize(1);
        }
        assertThat(platform.recorder.spikes()).hasSize(1);
        assertThat(platform.recorder.spikes().get(0).start()).isEqualTo(platform.start);
    }

    @Test
    void keepsAnHourOfTpsForEachWorldThatIsStillThere() {
        var platform = new Platform();
        platform.lag();
        platform.recorder.run();
        platform.healthy();
        for (int i = 0; i < 200; i++) {
            platform.recorder.run();
        }
        assertThat(platform.recorder.recentTps().get("default")).hasSize(180).doesNotContain(10.0);

        platform.health.worlds.clear();
        platform.recorder.run();
        assertThat(platform.recorder.recentTps()).isEmpty();
    }

    @Test
    void readingSpikesTwiceChangesNothingAndSavesNothing() {
        var platform = new Platform();
        platform.lag();
        platform.recorder.run();
        platform.advance();
        int saves = platform.store.saves;
        List<LagSpike> first = platform.recorder.spikes();
        List<LagSpike> second = platform.recorder.spikes();
        assertThat(second).isEqualTo(first);
        assertThat(platform.store.saves).isEqualTo(saves);
    }

    @Test
    void lagReturningWithin60SecondsIsOneSpikeWhileStillOpen() {
        var platform = new Platform();
        platform.lag();
        platform.recorder.run();
        platform.advance();
        platform.healthy();
        platform.recorder.run();
        platform.advance();
        platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(30));
        platform.lag();
        platform.recorder.run();
        assertThat(platform.recorder.spikes()).hasSize(1);
        assertThat(platform.saved()).hasSize(1);
    }

    @Test
    void aFailedSaveIsRetriedOnTheNextRun() throws Exception {
        var platform = new Platform();
        platform.store.failOnce = true;
        platform.lag();
        platform.recorder.run();
        assertThat(platform.recorder.spikes()).hasSize(1);
        platform.advance();
        platform.recorder.run();
        assertThat(platform.saved()).hasSize(1);
    }

    @Test
    void anOpenSpikeIsNotRewrittenEveryRun() {
        var platform = new Platform();
        platform.lag();
        platform.recorder.run(); // opens the spike: written once
        int saves = platform.store.saves;
        platform.advance();
        platform.recorder.run(); // still open: not rewritten
        platform.advance();
        platform.recorder.run(); // still open: not rewritten
        assertThat(platform.store.saves).isEqualTo(saves);
        assertThat(platform.recorder.spikes()).hasSize(1);
    }

    @Test
    void anOpenSpikeIsSavedOnShutdownAndLoadedByANewRecorder(@TempDir Path folder) throws Exception {
        var platform = new Platform();
        Path file = folder.resolve("LagSpikes.json");
        LagSpikeStore fileStore = new JsonLagSpikeStore(file, platform.log);
        LagSpikeRecorder recorder = new LagSpikeRecorder(
                platform.health, fileStore, platform.settings, SpikeActivity.none(), platform.clock, platform.log);
        platform.lag();
        recorder.run(); // opens the spike and writes it (open, end = now)
        // Shutdown run: a new recorder over the same file, with no live worlds, loads the open spike.
        FakeServerHealth emptyHealth = new FakeServerHealth();
        LagSpikeRecorder loaded = new LagSpikeRecorder(
                emptyHealth,
                new JsonLagSpikeStore(file, platform.log),
                platform.settings,
                SpikeActivity.none(),
                platform.clock,
                platform.log);
        loaded.run(); // loads the file into its snapshot
        assertThat(loaded.spikes()).hasSize(1);
        assertThat(loaded.spikes().get(0).end()).isNotNull();
    }

    @Test
    void aNewerVersionStoreLogsTheWarningOnce(@TempDir Path folder) throws Exception {
        var platform = new Platform();
        Path file = folder.resolve("LagSpikes.json");
        Files.writeString(file, "{\"saveVersion\":99,\"spikes\":[]}");
        LagSpikeStore store = new JsonLagSpikeStore(file, platform.log);
        LagSpikeRecorder recorder = new LagSpikeRecorder(
                platform.health, store, platform.settings, SpikeActivity.none(), platform.clock, platform.log);
        recorder.run();
        String warn = "WARN LagSpikes.json was made by a newer version of ControlCore; it is left untouched";
        long warnings =
                platform.log.lines.stream().filter(line -> line.equals(warn)).count();
        assertThat(warnings).isEqualTo(1);
        // The history is left untouched: nothing was read from the newer file.
        assertThat(recorder.spikes()).isEmpty();
    }

    @Test
    void spikesReadsThePublishedSnapshotWithoutLoadingFromDisk() {
        var platform = new Platform();
        platform.lag();
        platform.recorder.run(); // load() once, publishes the snapshot
        int loads = platform.store.loads;
        List<LagSpike> first = platform.recorder.spikes();
        List<LagSpike> second = platform.recorder.spikes();
        assertThat(second).isSameAs(first); // same published snapshot, no reload
        assertThat(platform.store.loads).isEqualTo(loads);
    }

    @Test
    void stoppingSavesHowLongAnOpenSpikeLasted() {
        var platform = new Platform();
        platform.lag();
        platform.recorder.run();
        platform.advance();
        platform.recorder.run();
        platform.advance();
        platform.recorder.runOnStop();
        assertThat(platform.saved()).hasSize(1);
        assertThat(platform.saved().get(0).lengthSeconds()).isEqualTo(40);
        assertThat(platform.saved().get(0).end()).isEqualTo(platform.clock.now);
    }

    @Test
    void savedSpikesAreShownBeforeTheFirstSample() {
        var platform = new Platform();
        platform.store.last = Optional.of(
                List.of(new LagSpike("default", platform.start, platform.start.plusSeconds(5), 5, 6, 300, 1, 2, "")));
        assertThat(platform.recorder.spikes()).hasSize(1);
    }

    @Test
    void historySwitchedOffShowsNoSpikes() {
        var platform = new Platform();
        platform.lag();
        platform.recorder.run();
        platform.settings.history.set(false);
        assertThat(platform.recorder.spikes()).isEmpty();
    }

    private final class Platform {
        final FakeClock clock = new FakeClock();
        final Instant start = clock.now;
        final FakeServerHealth health = new FakeServerHealth();
        final FakeStore store = new FakeStore();
        final RecordingLog log = new RecordingLog();
        final LagSpikeSettings settings;
        final LagSpikeRecorder recorder;
        final SettingsRegistry registry;

        Platform() {
            var settingStore = new net.ofatech.controlcore.fakes.FakeSettingStore();
            var bus = new net.ofatech.controlcore.application.event.DomainEventBus(log);
            registry = new SettingsRegistry(
                    settingStore,
                    new net.ofatech.controlcore.fakes.FakePlayerData(),
                    bus,
                    bus,
                    log,
                    new ModNames(),
                    new net.ofatech.controlcore.fakes.FakePlayerContext(),
                    new FakePlayers(),
                    new net.ofatech.controlcore.fakes.FakeSettingLayers());
            settings = new LagSpikeSettings(registry);
            assertThat(settingStore.get(
                            net.ofatech.controlcore.domain.model.settings.SettingId.of("controlcore:health-history")))
                    .isEmpty();
            recorder = new LagSpikeRecorder(health, store, settings, SpikeActivity.none(), clock, log);
            assertThat(recorder.schedule().period()).contains(LagSpikeTask.PERIOD);
        }

        void lag() {
            health.worlds.clear();
            health.worlds.add(new WorldHealth("default", 4, 10, 30, 100.0, 100.0, true, false, 50));
        }

        void healthy() {
            health.worlds.clear();
            health.worlds.add(new WorldHealth("default", 4, 10, 30, 33.0, 33.0, true, false, 50));
        }

        void advance() {
            clock.now = clock.now.plus(LagSpikeTask.PERIOD);
        }

        List<LagSpike> saved() {
            return store.last.orElse(List.of());
        }
    }

    private final class FakeStore implements LagSpikeStore {
        Optional<List<LagSpike>> last = Optional.empty();
        boolean failOnce;
        int saves;
        int loads;

        @Override
        public Optional<List<LagSpike>> load() {
            loads++;
            return last;
        }

        @Override
        public boolean save(List<LagSpike> spikes) {
            if (failOnce) {
                failOnce = false;
                return false;
            }
            this.saves++;
            last = Optional.of(new ArrayList<>(spikes));
            return true;
        }

        @Override
        public boolean newer() {
            return false;
        }
    }
}
