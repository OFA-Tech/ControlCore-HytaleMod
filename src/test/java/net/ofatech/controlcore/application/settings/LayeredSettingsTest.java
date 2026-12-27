package net.ofatech.controlcore.application.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.SettingLayerChanged;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.LayeredRead;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.config.LayerValues;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlayerContext;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.FakePlayers;
import net.ofatech.controlcore.fakes.FakeSettingLayers;
import net.ofatech.controlcore.fakes.FakeSettingPermissionStore;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingLayers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LayeredSettingsTest {

    private static final SettingId SHOW_HINTS = SettingId.of("homes:show-hints");
    private static final SettingId LIMIT = SettingId.of("homes:limit");
    private static final SettingId LAYER_LIMIT = SettingId.of("homes:layer-limit");

    @TempDir
    private java.nio.file.Path tempDir;

    private final RecordingLog log = new RecordingLog();
    private final DomainEventBus bus = new DomainEventBus(log);
    private final FakeSettingStore store = new FakeSettingStore();
    private final FakePlayerData playerData = new FakePlayerData();
    private final FakeSettingLayers layers = new FakeSettingLayers();
    private final FakePlayerContext worlds = new FakePlayerContext();
    private final FakePlayers players = new FakePlayers();
    private final SettingsRegistry registry =
            new SettingsRegistry(store, playerData, bus, bus, log, new ModNames(), worlds, players, layers);

    private final PlayerInfo aliceInfo = players.join("alice");
    private final PlayerId alice = aliceInfo.id();
    private final PlayerInfo bobInfo = players.join("bob");
    private final PlayerId bob = bobInfo.id();
    private static final String NETHER = "nether";
    private static final String THE_END = "the_end";

    private final SettingDefinition<Boolean> showHints = SettingDefinition.player(
                    SHOW_HINTS.namespace(), SHOW_HINTS.key(), SettingType.bool(), true)
            .layered();
    private final SettingDefinition<Integer> limit =
            SettingDefinition.server(LIMIT.namespace(), LIMIT.key(), SettingType.integer(1, 10), 3);
    private final SettingDefinition<Integer> layerLimit = SettingDefinition.player(
                    LAYER_LIMIT.namespace(), LAYER_LIMIT.key(), SettingType.integer(1, 10), 3)
            .layered();

    @Test
    void aPlayerWithoutAValueGetsTheWorldsValue() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        layers.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false");

        LayeredRead read = registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                .value();

        assertThat(read.value()).isEqualTo("false");
        assertThat(read.layer()).isEqualTo(SettingLayer.WORLD);
        assertThat(read.world()).contains(NETHER);
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(bob), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("true");
    }

    @Test
    void aWorldWithoutAValueGetsTheServerDefault() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        layers.put(SHOW_HINTS, SettingLayer.SERVER, null, "false");

        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("false");
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .layer())
                .isEqualTo(SettingLayer.SERVER);
    }

    @Test
    void missingLayersFallBackToTheDefinitionDefault() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);

        LayeredRead read = registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                .value();

        assertThat(read.value()).isEqualTo("true");
        assertThat(read.layer()).isEqualTo(SettingLayer.DEFAULT);
        assertThat(read.world()).contains(NETHER);
    }

    @Test
    void thePlayersOwnValueWinsOverEveryLayer() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        playerData.put(alice, "setting:" + SHOW_HINTS, "false");
        layers.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "true");
        layers.put(SHOW_HINTS, SettingLayer.SERVER, null, "true");

        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("false");
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .layer())
                .isEqualTo(SettingLayer.PLAYER);
    }

    @Test
    void worldLayerAppliesOnlyInThatWorld() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        worlds.world(bob, THE_END);
        players.join("alice");
        players.join("bob");
        layers.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false");
        layers.put(SHOW_HINTS, SettingLayer.WORLD, THE_END, "true");

        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("false");
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(bob), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("true");

        worlds.world(alice, THE_END);

        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("true");
    }

    @Test
    void aServerSettingWithoutLayeredStaysSingleValue() {
        registry.register(limit).value();

        assertThat(registry.write(LIMIT, Optional.empty(), "7").isSuccess()).isTrue();
        assertThat(registry.writeWorld(LIMIT, NETHER, "true").error().code()).isEqualTo("Settings.NotLayered");
        assertThat(registry.read(LIMIT, Optional.empty()).value().value()).isEqualTo("7");
    }

    @Test
    void aNonLayeredPlayerSettingHasNoLayers() {
        var plain = SettingDefinition.player("homes", "plain", SettingType.bool(), true);
        registry.register(plain).value();
        SettingId plainId = SettingId.of("homes:plain");

        assertThat(registry.writeWorld(plainId, NETHER, "false").error().code()).isEqualTo("Settings.NotLayered");
        assertThat(registry.writeServerDefault(plainId, "false").error().code()).isEqualTo("Settings.NotLayered");
        playerData.put(alice, "setting:" + plainId, "false");
        assertThat(registry.read(plainId, Optional.of(alice)).value().value()).isEqualTo("false");
    }

    @Test
    void anOutOfRangeValueIsRefused() {
        registry.register(layerLimit).value();

        assertThat(registry.writeWorld(LAYER_LIMIT, NETHER, "99").isFailure()).isTrue();
        assertThat(registry.writeWorld(LAYER_LIMIT, NETHER, "99").error().code())
                .isEqualTo("Settings.InvalidValue");
        assertThat(registry.writeServerDefault(LAYER_LIMIT, "-1").isFailure()).isTrue();
        assertThat(layers.values).isEmpty();
        assertThat(registry.readLayers(LAYER_LIMIT, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("3");
    }

    @Test
    void aServerSettingRefusesLayerWrites() {
        registry.register(limit).value();

        assertThat(registry.writeWorld(LIMIT, NETHER, "7").error().code()).isEqualTo("Settings.NotLayered");
        assertThat(registry.resetWorld(LIMIT, NETHER).error().code()).isEqualTo("Settings.NotLayered");
        assertThat(registry.writeServerDefault(LIMIT, "7").error().code()).isEqualTo("Settings.NotLayered");
        assertThat(registry.resetServerDefault(LIMIT).error().code()).isEqualTo("Settings.NotLayered");
        assertThat(layers.values).isEmpty();
    }

    @Test
    void anInvalidStoredLayerValueIsSkippedLoggedOnceAndKeptInFile() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        layers.values.put(SHOW_HINTS, new LayerValues(Map.of(NETHER, "lots"), Optional.empty()));

        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("true");
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("true");
        assertThat(log.lines.stream().filter(line -> line.startsWith("WARN"))).hasSize(1);
        assertThat(layers.values.get(SHOW_HINTS).world()).containsEntry(NETHER, "lots");
    }

    @Test
    void blankWorldNameIsRefused() {
        registry.register(showHints).value();

        assertThat(registry.writeWorld(SHOW_HINTS, "", "false").isFailure()).isTrue();
        assertThat(registry.writeWorld(SHOW_HINTS, "", "false").error().code()).isEqualTo("Settings.BlankWorld");
        assertThat(registry.resetWorld(SHOW_HINTS, "  ").isFailure()).isTrue();
        assertThat(registry.resetWorld(SHOW_HINTS, "  ").error().code()).isEqualTo("Settings.BlankWorld");
        assertThat(layers.values).isEmpty();
    }

    @Test
    void valuesOfUnknownWorldsAreKeptListableAndRemovable() {
        registry.register(showHints).value();

        assertThat(registry.writeWorld(SHOW_HINTS, "mordor", "false").isSuccess())
                .isTrue();
        assertThat(layers.all().get(SHOW_HINTS).world()).containsEntry("mordor", "false");
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.of("mordor"))
                        .value()
                        .value())
                .isEqualTo("false");

        assertThat(registry.resetWorld(SHOW_HINTS, "mordor").isSuccess()).isTrue();
        assertThat(Optional.ofNullable(layers.all().get(SHOW_HINTS))
                        .map(LayerValues::world)
                        .orElse(Map.of()))
                .doesNotContainKey("mordor");
    }

    @Test
    void removingAnUnknownWorldValueCopiesTheFileFirst() {
        registry.register(showHints).value();
        layers.put(SHOW_HINTS, SettingLayer.WORLD, "mordor", "false");

        layers.copyFails = true;
        Result<SettingSnapshot> failed = registry.resetWorld(SHOW_HINTS, "mordor");
        assertThat(failed.isFailure()).isTrue();
        assertThat(failed.error().code()).isEqualTo("Storage.NotSaved");
        assertThat(layers.values.get(SHOW_HINTS).world()).containsEntry("mordor", "false");
        layers.copyFails = false;

        layers.flushFails = true;
        failed = registry.resetWorld(SHOW_HINTS, "mordor");
        assertThat(failed.isFailure()).isTrue();
        assertThat(layers.values.get(SHOW_HINTS).world()).containsEntry("mordor", "false");
        layers.flushFails = false;

        assertThat(registry.resetWorld(SHOW_HINTS, "mordor").isSuccess()).isTrue();
        assertThat(Optional.ofNullable(layers.all().get(SHOW_HINTS))
                        .map(LayerValues::world)
                        .orElse(Map.of()))
                .doesNotContainKey("mordor");
    }

    @Test
    void aDamagedLayersFileIsNeverOverwrittenAndReadsFallBack(@TempDir java.nio.file.Path dir)
            throws java.io.IOException {
        java.nio.file.Path file = dir.resolve("SettingLayers.json");
        java.nio.file.Files.writeString(file, "{ broken");
        JsonSettingLayers damaged = new JsonSettingLayers(file, log);

        assertThat(damaged.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).isEmpty();
        assertThat(damaged.problem()).isPresent();
        assertThat(damaged.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false")).isTrue();
        assertThat(damaged.problem().get().keptAs()).isPresent();
        assertThat(java.nio.file.Files.readString(
                        damaged.problem().get().keptAs().get()))
                .isEqualTo("{ broken");
        assertThat(new JsonSettingLayers(file, log).get(SHOW_HINTS, SettingLayer.WORLD, NETHER))
                .contains("false");
    }

    @Test
    void aNewerLayersFileIsNeverOverwrittenAndReadsFallBack(@TempDir java.nio.file.Path dir)
            throws java.io.IOException {
        java.nio.file.Path file = dir.resolve("SettingLayers.json");
        String newerText = """
                {
                  "saveVersion": 2,
                  "homes:show-hints": {
                    "world": {
                      "nether": "false"
                    }
                  }
                }
                """;
        java.nio.file.Files.writeString(file, newerText);
        JsonSettingLayers newer = new JsonSettingLayers(file, log);

        assertThat(newer.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).isEmpty();
        assertThat(newer.problem().get().newer()).isPresent();
        assertThat(newer.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false")).isFalse();
        assertThat(java.nio.file.Files.readString(file)).isEqualTo(newerText);
    }

    @Test
    void aReadWithoutPlayerSkipsTheWorldLayer() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        layers.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false");
        layers.put(SHOW_HINTS, SettingLayer.SERVER, null, "true");

        assertThat(registry.readLayers(SHOW_HINTS, Optional.empty(), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("true");
        assertThat(registry.readLayers(SHOW_HINTS, Optional.empty(), Optional.empty())
                        .value()
                        .layer())
                .isEqualTo(SettingLayer.SERVER);
        assertThat(registry.readLayers(SHOW_HINTS, Optional.empty(), Optional.of(NETHER))
                        .value()
                        .value())
                .isEqualTo("true");
    }

    @Test
    void aPlayerNotInAWorldSkipsTheWorldLayer() {
        registry.register(showHints).value();
        layers.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false");

        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("true");
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .layer())
                .isEqualTo(SettingLayer.DEFAULT);
    }

    @Test
    void playersAndActingForNeverWriteWorldOrServerLayers() {
        registry.register(showHints).value();
        var permissions = (Permissions) (player, node) -> false;
        var policy = new SettingPermissionPolicy(
                new FakeSettingPermissionStore(), permissions, registry, ChangeRecorder.NONE);
        var clock = new net.ofatech.controlcore.fakes.FakeClock();
        var history = new net.ofatech.controlcore.application.history.ChangeHistory(
                new net.ofatech.controlcore.fakes.FakeChangeLogStore(), clock, bus, log);
        var fakeBans = new net.ofatech.controlcore.fakes.FakeBans();
        var bansService = new net.ofatech.controlcore.application.bans.BansService(
                fakeBans, history, policy, permissions, texts(), clock, registry);
        var directory = new net.ofatech.controlcore.application.players.PlayerDirectory(
                players, playerData, bansService, new net.ofatech.controlcore.fakes.FakeAccessLists());
        var settings =
                new net.ofatech.controlcore.application.runtime.SettingsApiService(registry, null, policy, directory);

        assertThat(settings.layers().writeServerDefault(SHOW_HINTS, "false").isSuccess())
                .isTrue();

        assertThat(settings.actingFor(alice)
                        .layers()
                        .writeWorld(SHOW_HINTS, NETHER, "false")
                        .isFailure())
                .isTrue();
        assertThat(settings.actingFor(alice)
                        .layers()
                        .writeWorld(SHOW_HINTS, NETHER, "false")
                        .error()
                        .code())
                .isEqualTo("Settings.Forbidden");
        assertThat(settings.actingFor(alice)
                        .layers()
                        .writeServerDefault(SHOW_HINTS, "false")
                        .isFailure())
                .isTrue();
        assertThat(settings.actingFor(alice)
                        .layers()
                        .writeServerDefault(SHOW_HINTS, "false")
                        .error()
                        .code())
                .isEqualTo("Settings.Forbidden");
        assertThat(settings.actingFor(alice)
                        .layers()
                        .resetWorld(SHOW_HINTS, NETHER)
                        .isFailure())
                .isTrue();
        assertThat(settings.actingFor(alice)
                        .layers()
                        .resetServerDefault(SHOW_HINTS)
                        .isFailure())
                .isTrue();
    }

    @Test
    void aDisabledSettingRefusesLayerWritesAndResets() {
        var switchOff = SettingDefinition.server("homes", "switch", SettingType.bool(), false);
        var dependent = SettingDefinition.player("homes", "dependent", SettingType.bool(), true)
                .layered()
                .enabledWhen("homes:switch");
        registry.register(switchOff).value();
        registry.register(dependent).value();
        SettingId dependentId = SettingId.of("homes:dependent");

        assertThat(registry.writeWorld(dependentId, NETHER, "true").error().code())
                .isEqualTo("Settings.Disabled");
        assertThat(registry.resetWorld(dependentId, NETHER).error().code()).isEqualTo("Settings.Disabled");

        registry.write(SettingId.of("homes:switch"), Optional.empty(), "true");

        assertThat(registry.writeWorld(dependentId, NETHER, "true").isSuccess()).isTrue();
        assertThat(registry.resetWorld(dependentId, NETHER).isSuccess()).isTrue();
    }

    @Test
    void theOldSettingChangedIsSentWhenAPlayersValueInForceChanges() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        players.join("alice");
        List<SettingChanged> published = new CopyOnWriteArrayList<>();
        List<SettingLayerChanged> layered = new CopyOnWriteArrayList<>();
        bus.subscribe(SettingChanged.class, published::add);
        bus.subscribe(SettingLayerChanged.class, layered::add);

        assertThat(registry.writeWorld(SHOW_HINTS, NETHER, "false").isSuccess()).isTrue();

        assertThat(published)
                .containsExactly(
                        new SettingChanged(SHOW_HINTS, SettingScope.PLAYER, Optional.of(alice), "true", "false"));
        assertThat(layered)
                .containsExactly(new SettingLayerChanged(
                        SHOW_HINTS, SettingLayer.WORLD, Optional.of(NETHER), Optional.empty(), "", "false"));
    }

    @Test
    void theOldSettingChangedIsNotSentWhenNothingChanges() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        players.join("alice");
        List<SettingChanged> published = new CopyOnWriteArrayList<>();
        bus.subscribe(SettingChanged.class, published::add);

        assertThat(registry.writeWorld(SHOW_HINTS, NETHER, "false").isSuccess()).isTrue();
        assertThat(registry.writeWorld(SHOW_HINTS, NETHER, "false").isSuccess()).isTrue();

        assertThat(published).hasSize(1);
    }

    @Test
    void concurrentWritesAndReads() throws InterruptedException {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        worlds.world(bob, THE_END);
        players.join("alice");
        players.join("bob");

        CountDownLatch gate = new CountDownLatch(1);
        List<Throwable> failures = new CopyOnWriteArrayList<>();
        List<Thread> threads = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            threads.add(new Thread(() -> {
                try {
                    gate.await(10, TimeUnit.SECONDS);
                    for (int i = 0; i < 200; i++) {
                        registry.writeWorld(SHOW_HINTS, NETHER, i % 2 == 0 ? "true" : "false");
                        registry.writeWorld(SHOW_HINTS, THE_END, i % 2 == 0 ? "false" : "true");
                        registry.resetWorld(SHOW_HINTS, NETHER);
                        LayeredRead read = registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                                .value();
                        assertThat(read.value()).isIn("true", "false");
                    }
                } catch (Throwable e) {
                    failures.add(e);
                }
            }));
        }
        threads.forEach(Thread::start);
        gate.countDown();
        for (Thread thread : threads) {
            thread.join(60_000);
        }
        assertThat(failures).isEmpty();
        for (var entry : layers.all().entrySet()) {
            entry.getValue().world().forEach((world, value) -> assertThat(value).isIn("true", "false"));
        }
    }

    @Test
    void reRegisteringTheSettingKeepsTheLayers() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        layers.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false");
        layers.put(SHOW_HINTS, SettingLayer.SERVER, null, "true");

        registry.register(showHints.named("Show hints again"));

        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("false");
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(bob), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("true");
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(bob), Optional.empty())
                        .value()
                        .layer())
                .isEqualTo(SettingLayer.SERVER);
    }

    @Test
    void resetWorldRemovesOnlyThatLayer() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        playerData.put(alice, "setting:" + SHOW_HINTS, "false");
        layers.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "true");

        assertThat(registry.resetWorld(SHOW_HINTS, NETHER).isSuccess()).isTrue();
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("false");
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .layer())
                .isEqualTo(SettingLayer.PLAYER);
        assertThat(Optional.ofNullable(layers.all().get(SHOW_HINTS))
                        .map(LayerValues::world)
                        .orElse(Map.of()))
                .doesNotContainKey(NETHER);
    }

    @Test
    void resetServerDefaultRemovesOnlyTheServerDefault() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        playerData.put(alice, "setting:" + SHOW_HINTS, "false");
        layers.put(SHOW_HINTS, SettingLayer.SERVER, null, "true");

        assertThat(registry.resetServerDefault(SHOW_HINTS).isSuccess()).isTrue();
        assertThat(registry.readLayers(SHOW_HINTS, Optional.of(alice), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("false");
        assertThat(Optional.ofNullable(layers.all().get(SHOW_HINTS))
                        .map(LayerValues::server)
                        .orElse(Optional.empty()))
                .isEmpty();
    }

    @Test
    void aPlayerLayerWritePublishesLayeredEventToo() {
        registry.register(showHints).value();
        worlds.world(alice, NETHER);
        players.join("alice");
        List<SettingLayerChanged> layered = new CopyOnWriteArrayList<>();
        bus.subscribe(SettingLayerChanged.class, layered::add);

        registry.write(SHOW_HINTS, Optional.of(alice), "false");

        assertThat(layered)
                .containsExactly(new SettingLayerChanged(
                        SHOW_HINTS, SettingLayer.PLAYER, Optional.of(NETHER), Optional.of(alice), "", "false"));
    }

    private Texts texts() {
        return net.ofatech.controlcore.fakes.TestTexts.of(registry, players);
    }

    @Test
    void anOrdinaryReadSkipsAnInvalidWorldValueToTheServerDefault() {
        registry.register(layerLimit).value();
        worlds.world(alice, NETHER);
        layers.put(LAYER_LIMIT, SettingLayer.WORLD, NETHER, "lots");
        layers.put(LAYER_LIMIT, SettingLayer.SERVER, null, "7");

        assertThat(registry.read(LAYER_LIMIT, Optional.of(alice)).value().value())
                .isEqualTo("7");
    }

    @Test
    void aServerDefaultIsNotThePlayersOwnChange() {
        registry.register(layerLimit).value();
        layers.put(LAYER_LIMIT, SettingLayer.SERVER, null, "7");

        var snapshot = registry.read(LAYER_LIMIT, Optional.of(alice)).value();

        assertThat(snapshot.value()).isEqualTo("7");
        assertThat(snapshot.overridden()).isFalse();
    }

    @Test
    void aRemovedServerDefaultStaysRemovedAfterARestart(@TempDir java.nio.file.Path dir) {
        java.nio.file.Path file = dir.resolve("SettingLayers.json");
        var stored = new JsonSettingLayers(file, log);
        stored.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false");
        stored.put(SHOW_HINTS, SettingLayer.SERVER, null, "false");

        stored.remove(SHOW_HINTS, SettingLayer.SERVER, null);

        var again = new JsonSettingLayers(file, log);
        assertThat(again.get(SHOW_HINTS, SettingLayer.SERVER, null)).isEmpty();
        assertThat(again.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).contains("false");
    }

    @Test
    void removingTheLastValueKeepsWhatWeDoNotKnow(@TempDir java.nio.file.Path dir) throws java.io.IOException {
        java.nio.file.Path file = dir.resolve("SettingLayers.json");
        java.nio.file.Files.writeString(
                file,
                "{\"saveVersion\":1,\"homes:show-hints\":{\"note\":\"mine\",\"world\":{\"nether\":\"false\",\"end\":{\"x\":1}}}}");
        var stored = new JsonSettingLayers(file, log);

        stored.remove(SHOW_HINTS, SettingLayer.WORLD, NETHER);

        assertThat(java.nio.file.Files.readString(file))
                .contains("\"note\"", "\"mine\"", "\"end\"")
                .doesNotContain("nether");
    }

    @Test
    void aRefusedRestoreNeverTurnsTheServerDefaultIntoThePlayersOwnValue() {
        registry.register(layerLimit).value();
        layers.put(LAYER_LIMIT, SettingLayer.SERVER, null, "7");
        registry.requireFromMod(
                        LAYER_LIMIT,
                        value -> value.equals("9")
                                ? Result.failure(net.ofatech.controlcore.domain.result.Error.validation("T.No", "no"))
                                : Result.success())
                .value();

        var refused = registry.restoring(
                () -> registry.write(LAYER_LIMIT, Optional.of(alice), "9").value());

        assertThat(refused).hasSize(1);
        assertThat(playerData.get(alice, "setting/" + LAYER_LIMIT)).isEmpty();
        assertThat(registry.read(LAYER_LIMIT, Optional.of(alice)).value().overridden())
                .isFalse();
    }

    @Test
    void aRefusedRestorePutsTheLayersBack() {
        registry.register(layerLimit).value();
        layers.put(LAYER_LIMIT, SettingLayer.SERVER, null, "4");
        registry.requireFromMod(
                        LAYER_LIMIT,
                        value -> value.equals("9")
                                ? Result.failure(net.ofatech.controlcore.domain.result.Error.validation("T.No", "no"))
                                : Result.success())
                .value();

        var refused = registry.restoring(() -> {
            registry.writeServerDefault(LAYER_LIMIT, "9").value();
            registry.writeWorld(LAYER_LIMIT, NETHER, "9").value();
        });

        assertThat(refused).hasSize(2);
        assertThat(layers.get(LAYER_LIMIT, SettingLayer.SERVER, null)).contains("4");
        assertThat(layers.get(LAYER_LIMIT, SettingLayer.WORLD, NETHER)).isEmpty();
        assertThat(store.get(LAYER_LIMIT)).isEmpty();
    }

    @Test
    void aWorldSectionWeCannotReadIsNotWrittenOver(@TempDir java.nio.file.Path dir) throws java.io.IOException {
        java.nio.file.Path file = dir.resolve("SettingLayers.json");
        java.nio.file.Files.writeString(file, "{\"saveVersion\":1,\"homes:show-hints\":{\"world\":\"mine\"}}");
        var stored = new JsonSettingLayers(file, log);

        stored.put(SHOW_HINTS, SettingLayer.SERVER, null, "false");
        stored.remove(SHOW_HINTS, SettingLayer.SERVER, null);

        assertThat(java.nio.file.Files.readString(file)).contains("\"mine\"");
    }

    @Test
    void removingAWorldValueKeepsACopyOfTheFile(@TempDir java.nio.file.Path dir) throws java.io.IOException {
        java.nio.file.Path file = dir.resolve("SettingLayers.json");
        var stored = new JsonSettingLayers(file, log);
        stored.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false");
        String before = java.nio.file.Files.readString(file);

        stored.remove(SHOW_HINTS, SettingLayer.WORLD, NETHER);

        try (var files = java.nio.file.Files.list(dir)) {
            var copies = files.filter(path -> path.getFileName().toString().contains(".before-removal-"))
                    .toList();
            assertThat(copies).hasSize(1);
            assertThat(java.nio.file.Files.readString(copies.get(0))).isEqualTo(before);
        }
    }

    @Test
    void nothingIsRemovedWhileTheCopyCannotBeMade(@TempDir java.nio.file.Path dir) throws java.io.IOException {
        java.nio.file.Path file = dir.resolve("SettingLayers.json");
        var stored = new JsonSettingLayers(file, log);
        stored.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false");
        java.nio.file.Files.delete(file);
        java.nio.file.Files.createDirectory(file);

        assertThat(stored.remove(SHOW_HINTS, SettingLayer.WORLD, NETHER)).isFalse();
        assertThat(stored.remove(SHOW_HINTS, SettingLayer.WORLD, NETHER)).isFalse();
        assertThat(stored.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).contains("false");
    }

    @Test
    void anInvalidValueOfASettingWithoutLayersIsNotReportedAsInForce() {
        registry.register(limit).value();
        store.put(LIMIT, "lots");

        assertThat(registry.readLayers(LIMIT, Optional.empty(), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("3");
    }

    @Test
    void aPlayerWithTheirOwnValueCausesNoWorldLookup() {
        var setting = registry.register(layerLimit).value();
        layers.put(LAYER_LIMIT, SettingLayer.WORLD, NETHER, "7");
        playerData.put(alice, "setting:" + LAYER_LIMIT, "5");
        worlds.world(alice, NETHER);

        assertThat(setting.get(alice)).isEqualTo(5);
        assertThat(worlds.lookups).isZero();
    }

    @Test
    void aSettingWithoutWorldValuesCausesNoWorldLookup() {
        var setting = registry.register(layerLimit).value();
        layers.put(LAYER_LIMIT, SettingLayer.SERVER, null, "8");
        worlds.world(alice, NETHER);

        assertThat(setting.get(alice)).isEqualTo(8);
        assertThat(worlds.lookups).isZero();
    }

    @Test
    void theNextReadAfterAWorldChangeUsesTheNewWorld() {
        var setting = registry.register(layerLimit).value();
        layers.put(LAYER_LIMIT, SettingLayer.WORLD, NETHER, "7");
        layers.put(LAYER_LIMIT, SettingLayer.WORLD, THE_END, "9");

        worlds.world(alice, NETHER);
        assertThat(setting.get(alice)).isEqualTo(7);
        worlds.world(alice, THE_END);
        assertThat(setting.get(alice)).isEqualTo(9);
    }
}
