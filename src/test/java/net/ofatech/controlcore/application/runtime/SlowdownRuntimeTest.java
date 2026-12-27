package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HealthApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.SlowdownApi;
import net.ofatech.controlcore.application.slowdown.SlowdownService;
import net.ofatech.controlcore.domain.event.SlowdownChanged;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.server.SlowdownState;
import net.ofatech.controlcore.domain.model.server.SlowdownStatus;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.ports.system.ServerHealth.WorldHealth;
import net.ofatech.controlcore.fakes.FakePlatform;
import net.ofatech.controlcore.infrastructure.persistence.JsonSlowdownStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A lagging server sends less and spawns less, and gets exactly its own values back. */
class SlowdownRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private ModRuntime next;

    @BeforeEach
    void start() {
        platform.load.spawning.put("default", true);
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        set("controlcore:slowdown-protection", "true");
        tps(30, 30);
    }

    @AfterEach
    void stopNext() {
        if (next != null) {
            next.shutdown();
        }
    }

    @Test
    void stoppingTheServerSavesHowLongALagSpikeLasted() {
        tps(10, 30);
        pass(Duration.ofMinutes(2));

        runtime.shutdown();

        assertThat(platform.lagSpikeStore.saved)
                .singleElement()
                .satisfies(spike -> assertThat(spike.lengthSeconds()).isGreaterThanOrEqualTo(60));
    }

    @Test
    void doesNothingUntilItIsTurnedOn() {
        set("controlcore:slowdown-protection", "false");
        tps(10, 30);

        pass(Duration.ofMinutes(5));

        assertThat(platform.load.view).isEqualTo(12);
    }

    @Test
    void lowersAStepAMinuteDownToTheMinimumAndRestoresAStepEveryFiveMinutes() {
        tps(10, 30);
        pass(Duration.ofSeconds(50));
        assertThat(platform.load.view).isEqualTo(12);
        pass(Duration.ofSeconds(20));
        assertThat(platform.load.view).isEqualTo(10);
        pass(Duration.ofMinutes(5));
        assertThat(platform.load.view).isEqualTo(6);

        tps(30, 30);
        pass(Duration.ofSeconds(320));
        assertThat(platform.load.view).isEqualTo(8);
        pass(Duration.ofMinutes(11));
        assertThat(platform.load.view).isEqualTo(12);
        assertThat(platform.slowdown.state).isEqualTo(SlowdownState.NONE);
        assertThat(platform.load.spawning).containsEntry("default", true);
    }

    @Test
    void aWorldIsComparedWithItsOwnTarget() {
        tps(20, 20);

        pass(Duration.ofMinutes(5));

        assertThat(platform.load.view).isEqualTo(12);
    }

    @Test
    void anEmptyOrPausedWorldDoesNotCount() {
        platform.health.worlds.clear();
        platform.health.worlds.add(new WorldHealth("default", 0, 10, 30, 100, 100, true, false, 0));
        platform.health.worlds.add(new WorldHealth("other", 1, 10, 30, 100, 100, true, true, 0));

        pass(Duration.ofMinutes(5));

        assertThat(platform.load.view).isEqualTo(12);
    }

    @Test
    void spawningStopsOnlyWhenAskedAndComesBackWithTheLastStep() {
        set("controlcore:slowdown-spawning", "true");
        tps(10, 30);
        pass(Duration.ofMinutes(5));
        assertThat(platform.load.spawning).containsEntry("default", false);

        tps(30, 30);
        pass(Duration.ofSeconds(320));
        assertThat(platform.load.spawning).containsEntry("default", false);
        pass(Duration.ofMinutes(11));

        assertThat(platform.load.spawning).containsEntry("default", true);
    }

    @Test
    void aStopPutsEverythingBack() {
        set("controlcore:slowdown-spawning", "true");
        lag();

        runtime.shutdown();

        assertThat(platform.load.view).isEqualTo(12);
        assertThat(platform.load.spawning).containsEntry("default", true);
        assertThat(platform.slowdown.state).isEqualTo(SlowdownState.NONE);
    }

    @Test
    void aStartAfterACrashPutsEverythingBack() {
        FakePlatform server = startAfterACrash(8);

        assertThat(server.load.view).isEqualTo(12);
        assertThat(server.load.spawning).containsEntry("default", true);
    }

    @Test
    void aStopBetweenWritingItDownAndChangingItStillRestoresTheOldValue() {
        assertThat(startAfterACrash(10).load.view).isEqualTo(12);
    }

    /** The record says 10 was being lowered to 8, from 12. */
    private FakePlatform startAfterACrash(int view) {
        return startAfterACrash(new SlowdownState(12, 8, 8, List.of("default")), view);
    }

    private FakePlatform startAfterACrash(SlowdownState left, int view) {
        runtime.shutdown();
        FakePlatform server = new FakePlatform();
        server.load.view = view;
        server.load.spawning.put("default", false);
        server.slowdown.state = left;
        server.load.gone.addAll(platform.load.gone);
        next = new ModRuntime(server, SlowdownRuntimeTest.class.getClassLoader());
        next.setup();
        next.start();
        return server;
    }

    @Test
    void aWorldThatLoadsAfterTheStartGetsItsSpawningBackAtOnce() {
        set("controlcore:slowdown-spawning", "true");
        lag();
        SlowdownState left = platform.slowdown.state;
        FakePlatform server = new FakePlatform();
        next = new ModRuntime(server, SlowdownRuntimeTest.class.getClassLoader());
        runtime.shutdown();
        server.slowdown.state = left;
        server.settingStore.values.putAll(platform.settingStore.values);
        next.setup();
        next.start();

        server.load.spawning.put("default", false);
        server.scheduler.runAll();

        assertThat(server.load.spawning).containsEntry("default", true);
    }

    @Test
    void aLateWorldThatFailsIsTriedAgainLoggedOnceAndHoldsNothingElseUp() {
        set("controlcore:slowdown-spawning", "true");
        platform.load.spawning.put("second", true);
        lagIn("default", "second");
        SlowdownState left = platform.slowdown.state;
        FakePlatform server = new FakePlatform();
        next = new ModRuntime(server, SlowdownRuntimeTest.class.getClassLoader());
        runtime.shutdown();
        server.slowdown.state = left;
        server.settingStore.values.putAll(platform.settingStore.values);
        next.setup();
        next.start();

        server.load.spawning.put("default", false);
        server.load.spawning.put("second", false);
        server.load.spawningFails.add("default");
        server.scheduler.runAll();
        server.scheduler.runAll();

        assertThat(server.load.spawning).containsEntry("second", true);
        assertThat(server.slowdown.state.spawningOff()).containsExactly("default");
        assertThat(server.log.lines)
                .filteredOn(error -> error.startsWith("ERROR") && error.contains("spawning"))
                .hasSize(1);
        server.load.spawningFails.clear();
        server.scheduler.runAll();
        assertThat(server.load.spawning).containsEntry("default", true);
    }

    @Test
    void aLateWorldThatNoLongerExistsLeavesTheRecord() {
        set("controlcore:slowdown-spawning", "true");
        platform.load.spawning.put("second", true);
        lagIn("default", "second");
        SlowdownState left = platform.slowdown.state;
        FakePlatform server = new FakePlatform();
        next = new ModRuntime(server, SlowdownRuntimeTest.class.getClassLoader());
        runtime.shutdown();
        server.slowdown.state = left;
        server.settingStore.values.putAll(platform.settingStore.values);
        next.setup();
        next.start();

        server.load.gone.add("second");
        server.scheduler.runAll();

        assertThat(server.slowdown.state.spawningOff()).doesNotContain("second");
    }

    @Test
    void aPauseWhileTheProtectionIsOffSaysSoAndOneUnderAMinuteIsRefused() {
        assertThat(ControlCoreApi.get().slowdown().pause(Duration.ofSeconds(59)).isFailure())
                .isTrue();
        set("controlcore:slowdown-protection", "false");

        var paused = ControlCoreApi.get().slowdown().pause(Duration.ofHours(1));

        assertThat(paused.isFailure()).isTrue();
        assertThat(paused.error().code()).isEqualTo("Slowdown.Off");
        assertThat(ControlCoreApi.get().history().list(Optional.of(HistoryApi.Kind.SLOWDOWN), "", 9))
                .isEmpty();
    }

    @Test
    void aValueSomebodyElseSetIsLeftAloneUntilTheServerWasHealthy() {
        lag();
        platform.load.view = 9;

        pass(Duration.ofMinutes(3));
        assertThat(platform.load.view).isEqualTo(9);
        tps(30, 30);
        pass(Duration.ofSeconds(320));
        assertThat(platform.load.view).isEqualTo(9);
        lag();

        assertThat(platform.load.view).isEqualTo(7);
    }

    @Test
    void anAdminWhoSetsTheSameValueWins() {
        lag();

        set("server:max-view-radius", "10");
        pass(Duration.ofMinutes(3));
        assertThat(platform.load.view).isEqualTo(10);
        runtime.shutdown();

        assertThat(platform.load.view).isEqualTo(10);
    }

    @Test
    void nothingChangesIfItCannotBeWrittenDown() {
        platform.slowdown.writable = false;
        set("controlcore:slowdown-spawning", "true");

        tps(10, 30);
        pass(Duration.ofMinutes(5));

        assertThat(platform.load.view).isEqualTo(12);
        assertThat(platform.load.spawning).containsEntry("default", true);
    }

    @Test
    void lagSoonAfterAStepUpHoldsTheNextOneForHalfAnHour() {
        lag();
        tps(30, 30);
        pass(Duration.ofSeconds(320));
        assertThat(platform.load.view).isEqualTo(12);
        lag();
        assertThat(platform.load.view).isEqualTo(10);

        tps(30, 30);
        pass(Duration.ofMinutes(25));
        assertThat(platform.load.view).isEqualTo(10);
        pass(Duration.ofMinutes(6));

        assertThat(platform.load.view).isEqualTo(12);
    }

    @Test
    void turningItOffPutsEverythingBack() {
        lag();

        set("controlcore:slowdown-protection", "false");
        pass(Duration.ofSeconds(10));

        assertThat(platform.load.view).isEqualTo(12);
    }

    @Test
    void theLoweredValueIsNotKeptInTheConfigButTheOldOneIs() {
        lag();
        assertThat(platform.load.saved).isEmpty();
        tps(30, 30);
        pass(Duration.ofSeconds(320));

        assertThat(platform.load.saved).containsExactly(12);
    }

    @Test
    void afterACrashAnyValueDownToTheLowestOneSetIsOurs() {
        assertThat(startAfterACrash(new SlowdownState(12, 10, 6, List.of()), 7).load.view)
                .isEqualTo(12);
    }

    @Test
    void afterACrashAValueUnderTheLowestOneSetIsSomebodyElses() {
        assertThat(startAfterACrash(new SlowdownState(12, 10, 6, List.of()), 5).load.view)
                .isEqualTo(5);
    }

    @Test
    void anAdminWhoGoesBackToTheValueBeforeTheLastStepWins() {
        lag();
        pass(Duration.ofSeconds(60));
        assertThat(platform.load.view).isEqualTo(8);

        platform.load.view = 10;
        set("controlcore:slowdown-protection", "false");
        pass(Duration.ofSeconds(10));

        assertThat(platform.load.view).isEqualTo(10);
    }

    @Test
    void aDamagedRecordFileIsMovedAsideAndProtectionGoesOn(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("slowdown.json");
        Files.writeString(file, "not json");
        runtime.shutdown();
        FakePlatform server = new FakePlatform();
        server.slowdownFile = new JsonSlowdownStore(file, server.log);
        server.settingStore.values.putAll(platform.settingStore.values);
        next = new ModRuntime(server, SlowdownRuntimeTest.class.getClassLoader());
        next.setup();
        next.start();

        server.health.worlds.add(new WorldHealth("default", 1, 10, 30, 100, 100, true, false, 0));
        for (int i = 0; i < 30; i++) {
            server.clock.now = server.clock.now.plusSeconds(10);
            server.scheduler.runAll();
        }

        assertThat(server.load.view).isLessThan(12);
    }

    @Test
    void ourOwnStepsAreNotChangesFromOutside() {
        platform.load.onView = chunks -> platform.serverConfig.write("MaxViewRadius", String.valueOf(chunks));
        tps(30, 30);
        pass(Duration.ofMinutes(2));

        lag();
        pass(Duration.ofSeconds(40));

        assertThat(platform.log.lines).noneMatch(line -> line.contains("max-view-radius changed outside ControlCore"));
    }

    @Test
    void aTickThatWasAlreadyWaitingDoesNotLowerAfterTheStop() {
        lag();
        platform.clock.now = platform.clock.now.plusSeconds(70);

        runtime.shutdown();
        platform.scheduler.entries.forEach(entry -> entry.work.run());

        assertThat(platform.load.view).isEqualTo(12);
    }

    @Test
    void aViewDistanceThatCannotBeRestoredDoesNotStopSpawning() {
        set("controlcore:slowdown-spawning", "true");
        lag();
        platform.load.viewFails = true;

        set("controlcore:slowdown-protection", "false");
        pass(Duration.ofSeconds(10));

        assertThat(platform.load.spawning).containsEntry("default", true);
        assertThat(platform.slowdown.state.viewOld()).isEqualTo(12);
    }

    @Test
    void turningOffOnlySpawningBringsItBackAtTheNextCheck() {
        set("controlcore:slowdown-spawning", "true");
        lag();

        set("controlcore:slowdown-spawning", "false");
        pass(Duration.ofSeconds(10));

        assertThat(platform.load.spawning).containsEntry("default", true);
        assertThat(platform.load.view).isEqualTo(10);
    }

    @Test
    void anAdminsChoiceForAWorldWinsOverTheCrashRecovery() {
        runtime.shutdown();
        FakePlatform server = new FakePlatform();
        server.worlds.add("far").values.get("far").put("IsSpawningNPC", "true");
        server.slowdown.state = new SlowdownState(0, 0, 0, List.of("far"));
        next = new ModRuntime(server, SlowdownRuntimeTest.class.getClassLoader());
        next.setup();
        next.start();
        PlayerInfo boss = server.players.join("Admin");
        assertThat(server.commands
                        .run("cc-set", boss, Map.of("id", "world:far.is-spawning-npc", "value", "false"))
                        .isSuccess())
                .isTrue();

        server.load.spawning.put("far", false);
        server.scheduler.runAll();

        assertThat(server.load.spawning).containsEntry("far", false);
    }

    @Test
    void aWorldThatNoLongerExistsLeavesTheRecord() {
        platform.load.gone.add("dungeon-1");
        SlowdownState left = new SlowdownState(0, 0, 0, List.of("dungeon-1"));

        FakePlatform server = startAfterACrash(left, 12);
        server.scheduler.runAll();

        assertThat(server.slowdown.state).isEqualTo(SlowdownState.NONE);
    }

    @Test
    void theLowestValueEverSetIsStillOursAfterStepsUpAndDown() {
        tps(10, 30);
        pass(Duration.ofMinutes(5));
        tps(30, 30);
        pass(Duration.ofSeconds(630));
        tps(10, 30);
        pass(Duration.ofSeconds(70));
        assertThat(platform.load.view).isEqualTo(8);

        assertThat(startAfterACrash(platform.slowdown.state, 6).load.view).isEqualTo(12);
    }

    @Test
    void theLowerLimitMustStayUnderTheUpperOne() {
        assertThat(platform.commands
                        .run("cc-set", admin, Map.of("id", "controlcore:slowdown-below", "value", "75"))
                        .isSuccess())
                .isFalse();
        assertThat(platform.commands
                        .run("cc-set", admin, Map.of("id", "controlcore:slowdown-above", "value", "65"))
                        .isSuccess())
                .isFalse();
        set("controlcore:slowdown-above", "90");
        set("controlcore:slowdown-below", "80");
    }

    @Test
    void anAdminsWriteDoesNotSaveTheRecordOnTheCallingThread() {
        lag();
        platform.scheduler.holdApart = true;

        set("server:max-view-radius", "9");
        assertThat(platform.slowdown.state.viewOld()).isEqualTo(12);
        platform.scheduler.held.forEach(Runnable::run);

        assertThat(platform.slowdown.state).isEqualTo(SlowdownState.NONE);
    }

    @Test
    void aWorldWhoseSpawningWasAlreadyOffStaysOff() {
        set("controlcore:slowdown-spawning", "true");
        platform.load.spawning.put("quiet", false);
        lagIn("default", "quiet");
        assertThat(platform.load.spawning).containsEntry("default", false);

        set("controlcore:slowdown-protection", "false");
        pass(Duration.ofSeconds(10));

        assertThat(platform.load.spawning).containsEntry("default", true).containsEntry("quiet", false);
    }

    @Test
    void spawningIsNotTouchedWhileItsSwitchIsOff() {
        lag();

        assertThat(platform.load.view).isEqualTo(10);
        assertThat(platform.load.spawning).containsEntry("default", true);
    }

    @Test
    void bothSwitchesAreOffToStartWith() {
        runtime.shutdown();
        FakePlatform server = new FakePlatform();
        next = new ModRuntime(server, SlowdownRuntimeTest.class.getClassLoader());
        next.setup();
        next.start();

        for (String id : List.of("controlcore:slowdown-protection", "controlcore:slowdown-spawning")) {
            assertThat(ControlCoreApi.get()
                            .settings()
                            .read(SettingId.of(id), Optional.empty())
                            .value()
                            .value())
                    .isEqualTo("false");
        }
    }

    @Test
    void worldsThatLoadAndUnloadWhileLoweredGetTheirSpawningBack() {
        set("controlcore:slowdown-spawning", "true");
        lag();
        platform.load.spawning.put("new", true);
        lagIn("default", "new");
        pass(Duration.ofSeconds(60));
        assertThat(platform.load.spawning).containsEntry("new", false);
        platform.load.spawning.remove("default");

        set("controlcore:slowdown-protection", "false");
        pass(Duration.ofSeconds(10));
        assertThat(platform.load.spawning).containsEntry("new", true);
        assertThat(platform.slowdown.state.spawningOff()).containsExactly("default");

        platform.load.spawning.put("default", false);
        pass(Duration.ofSeconds(10));
        assertThat(platform.load.spawning).containsEntry("default", true);
    }

    @Test
    void betweenTheTwoLimitsNothingChanges() {
        lag();
        tps(21, 30);
        pass(Duration.ofMinutes(20));

        assertThat(platform.load.view).isEqualTo(10);
    }

    @Test
    void theCommandShowsWhatIsLoweredAndRestoreIsForAdmins() {
        lag();
        PlayerInfo player = normal("Player");

        assertThat(run("cc-slowdown", admin, Map.of())).contains("10, normally 12");
        assertThat(platform.commands.run("cc-slowdown", player, Map.of()).isSuccess())
                .isFalse();
        assertThat(platform.commands
                        .run("cc-slowdown-restore", player, Map.of())
                        .isSuccess())
                .isFalse();
        assertThat(platform.load.view).isEqualTo(10);
        run("cc-slowdown-restore", admin, Map.of());

        assertThat(platform.load.view).isEqualTo(12);
    }

    @Test
    void aPausePutsEverythingBackAndLowersNothingUntilItEnds() {
        lag();

        run("cc-slowdown-pause", admin, Map.of("minutes", 60));
        assertThat(platform.load.view).isEqualTo(12);
        pass(Duration.ofMinutes(59));
        assertThat(platform.load.view).isEqualTo(12);
        pass(Duration.ofMinutes(3));

        assertThat(platform.load.view).isLessThan(12);
    }

    @Test
    void theHealthPageCanPauseForAnyNumberOfMinutes() {
        lag();
        platform.commands.run(COMMAND, admin, Map.of());
        var health = platform.controlPanel.lastContent.diagnostics().orElseThrow();

        assertThat(health.act("slowdown:pause:2000").error().code()).isEqualTo("Slowdown.Pause");
        assertThat(health.act("slowdown:pause:soon").error().code()).isEqualTo("Slowdown.Pause");
        assertThat(health.act("slowdown:pause:240").value()).contains("240");
        pass(Duration.ofMinutes(239));
        assertThat(platform.load.view).isEqualTo(12);
        pass(Duration.ofMinutes(3));

        assertThat(platform.load.view).isLessThan(12);
    }

    @Test
    void theApiTellsTheStateAndActsOnlyForAdmins() {
        set("controlcore:slowdown-spawning", "true");
        lag();
        PlayerInfo player = normal("Player");
        SlowdownApi asPlayer = ControlCoreApi.get().slowdown().actingFor(player.id());

        SlowdownStatus status = ControlCoreApi.get().slowdown().status().value();
        assertThat(status.on()).isTrue();
        assertThat(status.speedPercent()).isEqualTo(33);
        assertThat(status.viewDistance()).isEqualTo(10);
        assertThat(status.normalViewDistance()).isEqualTo(12);
        assertThat(status.worldsWithoutSpawning()).containsExactly("default");
        assertThat(status.pausedUntil()).isEmpty();
        assertThat(asPlayer.status().isFailure()).isTrue();
        assertThat(asPlayer.restoreNow().isFailure()).isTrue();
        assertThat(asPlayer.pause(Duration.ofHours(1)).isFailure()).isTrue();
        assertThat(ControlCoreApi.get().slowdown().pause(Duration.ZERO).isFailure())
                .isTrue();
        assertThat(ControlCoreApi.get().slowdown().pause(Duration.ofHours(25)).isFailure())
                .isTrue();
        assertThat(platform.load.view).isEqualTo(10);
        assertThat(ControlCoreApi.get().slowdown().pause(Duration.ofHours(1)).isSuccess())
                .isTrue();

        assertThat(ControlCoreApi.get().slowdown().status().value().pausedUntil())
                .contains(platform.clock.now.plus(Duration.ofHours(1)));
        assertThat(platform.load.spawning).containsEntry("default", true);
    }

    @Test
    void everyStepIsInHistoryCannotBeRolledBackAndTellsAdmins() {
        List<SlowdownChanged> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(SlowdownChanged.class, heard::add);
        PlayerInfo player = normal("Player");
        set("controlcore:slowdown-spawning", "true");

        lag();

        List<HistoryApi.Change> changes =
                ControlCoreApi.get().history().list(Optional.of(HistoryApi.Kind.SLOWDOWN), "", 9);
        assertThat(changes).hasSize(2);
        assertThat(ControlCoreApi.get()
                        .history()
                        .rollback(changes.getFirst().id())
                        .isFailure())
                .isTrue();
        assertThat(platform.load.view).isEqualTo(10);
        assertThat(platform.messenger.textsTo(admin.id())).anyMatch(text -> text.contains("from 12 to 10"));
        assertThat(platform.messenger.textsTo(player.id())).isEmpty();
        assertThat(ControlCoreApi.get()
                        .history()
                        .actingFor(player.id())
                        .list(Optional.of(HistoryApi.Kind.SLOWDOWN), "", 9))
                .isEmpty();
        assertThat(ControlCoreApi.get()
                        .history()
                        .actingFor(admin.id())
                        .list(Optional.of(HistoryApi.Kind.SLOWDOWN), "", 9))
                .hasSize(2);
        assertThat(heard).isNotEmpty();
        assertThat(heard.getLast().status().viewDistance()).isEqualTo(10);
    }

    @Test
    void healthShowsWhatIsLowered() {
        lag();

        assertThat(ControlCoreApi.get().health().sections())
                .flatExtracting(section -> section.lines().stream()
                        .map(line -> line.label() + ": " + line.value())
                        .toList())
                .anyMatch(line -> line.toString().contains("10, normally 12"));
    }

    @Test
    void theServerConfigRowSaysItIsLowered() {
        lag();
        SettingId id = SettingId.of("server:max-view-radius");

        assertThat(ControlCoreApi.get()
                        .settings()
                        .read(id, Optional.empty())
                        .value()
                        .definition()
                        .description())
                .contains("normally 12");
    }

    @Test
    void onlyAdminsReadThatTheViewDistanceIsLowered() {
        lag();
        PlayerInfo viewer = platform.players.join("Viewer");
        platform.commands.run(
                "cc-perm", admin, Map.of("target", "server:max-view-radius", "side", "view", "node", "everyone"));
        platform.deniedNodesFor.put(viewer.id(), List.of("settings", "admin"));

        assertThat(ControlCoreApi.get()
                        .settings()
                        .actingFor(viewer.id())
                        .read(SettingId.of("server:max-view-radius"), Optional.empty())
                        .value()
                        .definition()
                        .description())
                .doesNotContain("normally");
    }

    @Test
    void theEventIsSentWithoutHoldingTheLock() {
        var blocked = new java.util.concurrent.atomic.AtomicBoolean();
        var asked = new java.util.concurrent.atomic.AtomicBoolean();
        ControlCoreApi.get().events().subscribe(SlowdownChanged.class, changed -> {
            if (asked.compareAndSet(false, true)) {
                Thread other = new Thread(() -> ControlCoreApi.get().slowdown().pause(Duration.ofHours(1)));
                other.start();
                try {
                    other.join(2000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                blocked.set(other.isAlive());
            }
        });

        lag();

        assertThat(asked).isTrue();
        assertThat(blocked).isFalse();
    }

    private String run(String command, PlayerInfo sender, Map<String, Object> arguments) {
        var result = platform.commands.run(command, sender, arguments);
        assertThat(result.isSuccess()).as(command).isTrue();
        return result.value().text().orElse("");
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(player.id(), List.of("settings", "admin"));
        return player;
    }

    @Test
    void nothingWaitsForASlowDiskAndNothingIsLoweredBeforeItIsWrittenDown() throws Exception {
        CountDownLatch disk = new CountDownLatch(1);
        platform.slowdown.block = disk;
        Thread tick = Thread.ofVirtual().start(this::lag);
        assertThat(platform.slowdown.writing.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(platform.commands.run("cc-slowdown", admin, Map.of()).isSuccess())
                .isTrue();

        assertThat(tick.isAlive()).isTrue();
        assertThat(platform.load.view).isEqualTo(12);
        disk.countDown();
        tick.join(Duration.ofSeconds(20));
        assertThat(platform.load.view).isEqualTo(10);
        assertThat(platform.slowdown.state.viewOld()).isEqualTo(12);
    }

    @Test
    void anAdminsRestoreDoesNotWaitForTheDisk() throws Exception {
        lag();
        CountDownLatch disk = new CountDownLatch(1);
        platform.slowdown.block = disk;
        platform.scheduler.apartOnThreads = true;

        assertThat(platform.commands.run("cc-slowdown-restore", admin, Map.of()).isSuccess())
                .isTrue();

        assertThat(platform.load.view).isEqualTo(12);
        assertThat(platform.slowdown.state.viewOld()).isEqualTo(12);
        disk.countDown();
        for (Thread thread : platform.scheduler.threads) {
            thread.join(Duration.ofSeconds(10));
        }
        assertThat(platform.slowdown.state).isEqualTo(SlowdownState.NONE);
    }

    @Test
    void aPauseWhileTheRecordIsBeingWrittenStopsTheStep() throws Exception {
        CountDownLatch disk = new CountDownLatch(1);
        platform.slowdown.block = disk;
        Thread tick = Thread.ofVirtual().start(this::lag);
        assertThat(platform.slowdown.writing.await(5, TimeUnit.SECONDS)).isTrue();
        platform.scheduler.apartOnThreads = true;

        assertThat(platform.commands
                        .run("cc-slowdown-pause", admin, Map.of("minutes", 10))
                        .isSuccess())
                .isTrue();
        disk.countDown();
        tick.join(Duration.ofSeconds(20));
        for (Thread thread : platform.scheduler.threads) {
            thread.join(Duration.ofSeconds(10));
        }

        assertThat(platform.load.view).isEqualTo(12);
        assertThat(platform.slowdown.state).isEqualTo(SlowdownState.NONE);
    }

    @Test
    void aFailedRestoreRecordIsWrittenLater() {
        lag();
        platform.slowdown.writable = false;
        platform.commands.run("cc-slowdown-restore", admin, Map.of());
        platform.slowdown.writable = true;
        tps(30, 30);

        pass(Duration.ofSeconds(70));

        assertThat(platform.slowdown.state).isEqualTo(SlowdownState.NONE);
    }

    @Test
    void aStopWritesTheLastRecordItself() {
        lag();
        platform.scheduler.holdApart = true;

        runtime.shutdown();

        assertThat(platform.slowdown.state).isEqualTo(SlowdownState.NONE);
    }

    private void lagIn(String... worlds) {
        platform.health.worlds.clear();
        for (String world : worlds) {
            platform.health.worlds.add(new WorldHealth(world, 1, 10, 30, 100, 100, true, false, 0));
        }
        pass(Duration.ofSeconds(70));
    }

    private void lag() {
        tps(10, 30);
        pass(Duration.ofSeconds(70));
    }

    private void tps(int now, int target) {
        platform.health.worlds.clear();
        platform.health.worlds.add(
                new WorldHealth("default", 1, 10, target, 1000.0 / now, 1000.0 / now, true, false, 0));
    }

    private void pass(Duration time) {
        for (long second = 0; second < time.toSeconds(); second += 10) {
            platform.clock.now = platform.clock.now.plusSeconds(10);
            platform.scheduler.runAll();
        }
    }

    private void set(String id, String value) {
        assertThat(platform.commands
                        .run("cc-set", admin, Map.of("id", id, "value", value))
                        .isSuccess())
                .isTrue();
    }

    @Test
    void aRetryThatThrowsDoesNotSkipTheStep() {
        lag();
        pass(Duration.ofMinutes(5));
        platform.slowdown.writable = false;
        tps(30, 30);
        pass(Duration.ofSeconds(320));
        assertThat(platform.load.view).isEqualTo(8);
        platform.slowdown.saveThrows = new InternalError("vm");
        platform.scheduler.holdApart = true;

        for (int i = 0; i < 40; i++) {
            try {
                platform.clock.now = platform.clock.now.plusSeconds(61);
                platform.scheduler.runAll();
            } catch (InternalError expected) {
                // Passed on to the scheduler, after the step.
            }
        }

        platform.slowdown.saveThrows = null;
        assertThat(platform.load.view).isGreaterThan(8);
    }

    @Test
    void aStopThatFailsHalfWayStillWritesWhatIsWaiting() {
        set("controlcore:slowdown-spawning", "true");
        lag();
        platform.scheduler.holdApart = true;
        platform.load.spawningThrows = new InternalError("vm");

        assertThatThrownBy(runtime::shutdown).isInstanceOf(InternalError.class);

        assertThat(platform.slowdown.state.viewOld()).isZero();
    }

    @Test
    void aViewDistanceThatCannotBePutBackIsLoggedOnce() {
        lag();
        platform.load.viewFails = true;
        set("controlcore:slowdown-protection", "false");

        pass(Duration.ofSeconds(50));

        assertThat(platform.log.lines)
                .filteredOn(line -> line.startsWith("ERROR") && line.contains("view distance back"))
                .hasSize(1);
    }

    @Test
    void aRestoreThatCannotBeSavedIsShownOnHealth() {
        lag();
        platform.slowdown.writable = false;

        platform.commands.run("cc-slowdown-restore", admin, Map.of());

        assertThat(ControlCoreApi.get().health().sections().toString()).contains("Not saved yet");
    }

    @Test
    void aRestoreWhileAStepIsBeingWrittenWinsOnDiskToo() throws Exception {
        lag();
        CountDownLatch disk = new CountDownLatch(1);
        platform.slowdown.writing = new CountDownLatch(1);
        platform.slowdown.block = disk;
        Thread tick = Thread.ofVirtual().start(() -> pass(Duration.ofSeconds(60)));
        assertThat(platform.slowdown.writing.await(5, TimeUnit.SECONDS)).isTrue();
        platform.scheduler.apartOnThreads = true;

        platform.commands.run("cc-slowdown-restore", admin, Map.of());
        disk.countDown();
        tick.join(Duration.ofSeconds(20));
        for (Thread thread : platform.scheduler.threads) {
            thread.join(Duration.ofSeconds(10));
        }

        assertThat(platform.load.view).isEqualTo(12);
        assertThat(platform.slowdown.state).isEqualTo(SlowdownState.NONE);
    }

    @Test
    void theTimersDoNotWaitForTheDiskBeforeALowering() throws Exception {
        CountDownLatch disk = new CountDownLatch(1);
        platform.slowdown.block = disk;
        platform.scheduler.apartOnThreads = true;

        Thread tick = Thread.ofVirtual().start(this::lag);

        assertThat(tick.join(Duration.ofSeconds(3))).isTrue();
        assertThat(platform.load.view).isEqualTo(12);
        disk.countDown();
        for (Thread thread : platform.scheduler.threads) {
            thread.join(Duration.ofSeconds(10));
        }
        assertThat(platform.load.view).isEqualTo(10);
    }

    @Test
    void aStepThatAnAdminOvertookIsNeverOnDisk() {
        platform.scheduler.holdApart = true;
        lag();
        List<Runnable> steps = List.copyOf(platform.scheduler.held);
        assertThat(steps)
                .filteredOn(step -> step.getClass().getName().startsWith(SlowdownService.class.getName()))
                .hasSize(1);
        run("cc-slowdown-restore", admin, Map.of());

        steps.forEach(Runnable::run);

        assertThat(platform.slowdown.state).isEqualTo(SlowdownState.NONE);
        assertThat(platform.load.view).isEqualTo(12);
    }

    @Test
    void aStopDoesNotWaitForAHungDisk() {
        lag();
        CountDownLatch disk = new CountDownLatch(1);
        platform.slowdown.block = disk;
        platform.scheduler.holdApart = true;

        runtime.shutdown();

        assertThat(platform.log.contains("was not written before the server stopped"))
                .isTrue();
        disk.countDown();
    }

    @Test
    void aDamagedRecordFileCanStillBeWritten(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("slowdown.json");
        Files.writeString(file, "not json");
        JsonSlowdownStore store = new JsonSlowdownStore(file, platform.log);

        store.load();

        assertThat(store.usable()).isTrue();
        Path blocked = file.resolve("under-a-file.json");
        Files.writeString(file, "{}");
        JsonSlowdownStore unwritable = new JsonSlowdownStore(blocked, platform.log);
        assertThat(unwritable.save(SlowdownState.NONE)).isFalse();
        assertThat(unwritable.save(SlowdownState.NONE)).isFalse();
        assertThat(platform.log.lines)
                .filteredOn(line -> line.startsWith("ERROR") && line.contains("Could not save"))
                .hasSize(1);
    }

    @Test
    void entityCountIsShownOnTheWorldLine() {
        platform.health.worlds.clear();
        platform.health.worlds.add(new WorldHealth("default", 1, 10, 30, 10.0, 10.0, true, false, 1240));
        List<String> values = ControlCoreApi.get().health().sections().stream()
                .flatMap(section -> section.lines().stream().map(HealthApi.Line::value))
                .toList();
        assertThat(values).anyMatch(value -> value.contains("1240 entities"));
    }

    @Test
    void exactlyTheLimitDoesNotWarn() {
        platform.health.worlds.clear();
        platform.health.worlds.add(new WorldHealth("default", 1, 10, 30, 10.0, 10.0, true, false, 5000));
        assertThat(worldLine("default").warning()).isFalse();
    }

    @Test
    void aboveTheLimitWarns() {
        platform.health.worlds.clear();
        platform.health.worlds.add(new WorldHealth("default", 1, 10, 30, 10.0, 10.0, true, false, 5001));
        assertThat(worldLine("default").warning()).isTrue();
    }

    @Test
    void unknownCountShowsNoEntityTextAndNoWarning() {
        platform.health.worlds.clear();
        platform.health.worlds.add(new WorldHealth("default", 1, 10, 30, 10.0, 10.0, true, false, -1));
        HealthApi.Line line = worldLine("default");
        assertThat(line.value()).doesNotContain("entities");
        assertThat(line.warning()).isFalse();
    }

    @Test
    void badEntityWarningValuesAreRefusedAndOldValueStays() {
        SettingId id = SettingId.of("controlcore:entity-warning");
        String before = valueOf(id);
        for (String bad : List.of("0", "-1", "NaN", "abc")) {
            assertThat(platform.commands
                            .run("cc-set", admin, Map.of("id", id.toString(), "value", bad))
                            .isSuccess())
                    .isFalse();
            assertThat(valueOf(id)).isEqualTo(before);
        }
    }

    @Test
    void nonAdminSeesNoEntityCountAdminDoes() {
        PlayerInfo guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(guest.id(), List.of("settings", "admin"));
        assertThat(ControlCoreApi.get().health().actingFor(guest.id()).sections())
                .isEmpty();
        platform.health.worlds.clear();
        platform.health.worlds.add(new WorldHealth("default", 1, 10, 30, 10.0, 10.0, true, false, 1240));
        List<String> values = ControlCoreApi.get().health().actingFor(admin.id()).sections().stream()
                .flatMap(section -> section.lines().stream().map(HealthApi.Line::value))
                .toList();
        assertThat(values).anyMatch(value -> value.contains("1240 entities"));
        assertThat(ControlCoreApi.get().health().actingFor(guest.id()).sections())
                .isEmpty();
    }

    @Test
    void aChangedEntityWarningAppliesOnTheNextRead() {
        platform.health.worlds.clear();
        platform.health.worlds.add(new WorldHealth("default", 1, 10, 30, 10.0, 10.0, true, false, 3000));
        assertThat(worldLine("default").warning()).isFalse();

        assertThat(platform.commands
                        .run("cc-set", admin, Map.of("id", "controlcore:entity-warning", "value", "2000"))
                        .isSuccess())
                .isTrue();

        assertThat(worldLine("default").warning()).isTrue();
    }

    @Test
    void entityCountAppearsInDiagnosticsReport() {
        platform.health.worlds.clear();
        platform.health.worlds.add(new WorldHealth("default", 1, 10, 30, 10.0, 10.0, true, false, 1240));
        String path = ControlCoreApi.get()
                .health()
                .actingFor(admin.id())
                .writeReport()
                .value();
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        assertThat(platform.reports.files.get(fileName)).contains("1240 entities");
    }

    private HealthApi.Line worldLine(String world) {
        return ControlCoreApi.get().health().sections().stream()
                .flatMap(section -> section.lines().stream())
                .filter(line -> line.label().equals(world))
                .findFirst()
                .orElseThrow();
    }

    private String valueOf(SettingId id) {
        var read = ControlCoreApi.get().settings().read(id, Optional.empty());
        assertThat(read.isSuccess()).as("read " + id).isTrue();
        return read.value().value();
    }

    @Test
    void entityWarningSettingIsRegisteredAndRead() {
        var definition = ControlCoreApi.get().settings().definition(SettingId.of("controlcore:entity-warning"));
        assertThat(definition).isPresent();
        assertThat(definition.get().id().toString()).isEqualTo("controlcore:entity-warning");
        assertThat(definition.get().defaultValue()).isEqualTo(5000);
        assertThat(valueOf(SettingId.of("controlcore:entity-warning"))).isEqualTo("5000");
    }
}
