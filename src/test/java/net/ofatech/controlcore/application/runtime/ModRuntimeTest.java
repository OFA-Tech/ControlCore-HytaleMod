package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.fakes.FakePlatform;
import net.ofatech.controlcore.fakes.TestModPlatforms;
import net.ofatech.controlcore.fakes.TestModules;
import org.junit.jupiter.api.Test;

class ModRuntimeTest extends RuntimeTestBase {

    @org.junit.jupiter.api.AfterEach
    void noFailingModules() {
        TestModules.failure = null;
    }

    @Test
    void setupResolvesAndRegistersEveryComponent() {
        runtime.setup();

        assertThat(platform.commands.commands).containsKey(COMMAND);
        var spec = platform.commands.commands.get(COMMAND).spec();
        assertThat(spec.permission())
                .as("checked per setting when the command runs")
                .isEmpty();
        assertThat(spec.playerOnly()).isTrue();
        assertThat(platform.connectedPublisher).isNotNull();
        assertThat(platform.log.contains("Set up on Fake")).isTrue();
    }

    @Test
    void anInstalledModIntegrationOffersItsCapability() {
        platform.mods.loaded.add(TestModPlatforms.WORKING);
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");

        var greeter = runtime.capabilities().find(TestModPlatforms.Greeter.class);

        assertThat(greeter).isPresent();
        assertThat(greeter.get().greet(admin.id()).isSuccess()).isTrue();
        assertThat(TestModPlatforms.OPENED).containsExactly(admin.id());
    }

    @Test
    void twoIntegrationsOfferingTheSameCapabilityAreDecidedByModIdNotByLoadOrder() {
        platform.mods.loaded.add(TestModPlatforms.EARLY);
        platform.mods.loaded.add(TestModPlatforms.LATE);
        runtime.setup();
        runtime.start();

        var shared = runtime.capabilities().find(TestModPlatforms.Shared.class);

        assertThat(shared).isPresent();
        assertThat(shared.get().owner()).isEqualTo(TestModPlatforms.LATE);
        assertThat(ControlCoreApi.get().clashes().list()).singleElement().satisfies(clash -> {
            assertThat(clash.winner().modId()).isEqualTo("test:alpha");
            assertThat(clash.losers()).extracting(loser -> loser.modId()).containsExactly("test:zulu");
        });
    }

    @Test
    void aBrokenModPlatformStaysIsolated() {
        platform.mods.loaded.add(TestModPlatforms.WORKING);
        platform.mods.loaded.add(TestModPlatforms.BROKEN);
        runtime.setup();

        runtime.start();

        assertThat(platform.log.contains("Integration with Test:Broken failed")).isTrue();
        assertThat(ControlCoreApi.get().controlPanel().isAvailable()).isTrue();
    }

    @Test
    void apiIsAvailableOnlyBetweenSetupAndShutdown() {
        assertThat(ControlCoreApi.find()).isEmpty();
        assertThatThrownBy(ControlCoreApi::get).isInstanceOf(IllegalStateException.class);

        runtime.setup();
        ControlCoreApi api = ControlCoreApi.get();
        assertThat(api.apiVersion()).isEqualTo(ControlCoreApi.VERSION);

        runtime.shutdown();
        assertThat(ControlCoreApi.find()).isEmpty();
    }

    @Test
    void otherModsCanOpenThePanelAndListenToGameEvents() {
        platform.mods.loaded.add(TestModPlatforms.WORKING);
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");
        var joined = new ArrayList<PlayerJoined>();
        ControlCoreApi.get().events().subscribe(PlayerJoined.class, joined::add);

        platform.connectedPublisher.publish(new PlayerJoined(admin));
        var result = ControlCoreApi.get().controlPanel().open(admin.id(), ControlPanelRequest.ALL);

        assertThat(joined).hasSize(1);
        assertThat(result.isSuccess()).isTrue();
    }

    @Test
    void tasksAreScheduledAndRunOnceMoreAtShutdown() {
        runtime.setup();
        runtime.start();

        assertThat(platform.scheduler.entries)
                .extracting(entry -> entry.period)
                .containsExactlyInAnyOrder(
                        Duration.ofSeconds(10),
                        Duration.ofHours(1),
                        Duration.ofMinutes(5),
                        Duration.ofSeconds(5),
                        Duration.ofSeconds(5),
                        Duration.ofSeconds(5),
                        Duration.ofSeconds(10),
                        Duration.ofSeconds(10),
                        Duration.ofSeconds(15),
                        Duration.ofSeconds(20),
                        Duration.ofSeconds(30),
                        Duration.ofSeconds(1),
                        null,
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(1),
                        null);
        platform.scheduler.runAll();
        assertThat(platform.playerData.flushes).isEqualTo(1);

        runtime.shutdown();
        assertThat(platform.scheduler.entries)
                .allSatisfy(entry -> assertThat(entry.cancelled).isTrue());
        assertThat(platform.playerData.flushes).isEqualTo(2);
    }

    @Test
    void emptyHandKeysAreAppliedAtStartAndWhenTheSettingChanges() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");

        assertThat(platform.emptyHandKeys).as("on by default").isTrue();
        platform.commands.run("cc-set", admin, Map.of("id", "controlcore:empty-hand-keys", "value", "false"));
        assertThat(platform.emptyHandKeys).isFalse();
        platform.commands.run("cc-set", admin, Map.of("id", "controlcore:empty-hand-keys", "value", "true"));
        assertThat(platform.emptyHandKeys).as("and back on").isTrue();
    }

    @Test
    void aModuleThatFailsToShutDownStopsNoOtherCleanUp() {
        for (Error failure : new Error[] {
            new NoClassDefFoundError("gone"), new StackOverflowError("deep"), new AssertionError("wrong")
        }) {
            TestModules.failure = failure;
            TestModules.SHUT_DOWN.clear();
            ModRuntime again = new ModRuntime(new FakePlatform(), RuntimeTestBase.class.getClassLoader());
            again.setup();

            again.shutdown();

            assertThat(TestModules.SHUT_DOWN).containsExactly("first");
        }
    }

    @Test
    void aFatalErrorInShutdownIsPassedOnAfterTheRest() {
        for (Error fatal : new Error[] {new OutOfMemoryError("heap"), new InternalError("vm")}) {
            TestModules.failure = fatal;
            TestModules.SHUT_DOWN.clear();
            FakePlatform other = new FakePlatform();
            ModRuntime again = new ModRuntime(other, RuntimeTestBase.class.getClassLoader());
            again.setup();

            assertThatThrownBy(again::shutdown).isSameAs(fatal);

            assertThat(TestModules.SHUT_DOWN).containsExactly("first");
            assertThat(other.log.lines).anyMatch(line -> line.contains(fatal.getMessage()));
        }
    }

    @Test
    void aModIntegrationThatFailsWithAnyErrorStaysIsolated() {
        Error before = TestModPlatforms.brokenWith;
        TestModPlatforms.brokenWith = new AssertionError("integration");
        try {
            platform.mods.loaded.add(TestModPlatforms.BROKEN);
            runtime.setup();

            runtime.start();

            assertThat(platform.log.contains("Integration with Test:Broken failed"))
                    .isTrue();
        } finally {
            TestModPlatforms.brokenWith = before;
        }
    }

    @Test
    void aModIntegrationThatCannotBeCreatedStaysIsolated() {
        TestModPlatforms.brokenAtCreation = new NoClassDefFoundError("at/example/Gone");
        try {
            runtime.setup();

            runtime.start();

            assertThat(platform.log.contains("Could not create mod platform")).isTrue();
        } finally {
            TestModPlatforms.brokenAtCreation = null;
        }
    }

    @Test
    void aFailingShutdownStillReleasesClosesAndClears() {
        platform.mods.loaded.add(TestModPlatforms.WORKING);
        TestModules.failure = new OutOfMemoryError("heap");
        TestModules.SHUT_DOWN.clear();
        TestModPlatforms.RELEASED.clear();
        runtime.setup();
        runtime.start();
        platform.scheduler.cancelThrows = new InternalError("vm");

        assertThatThrownBy(runtime::shutdown)
                .isSameAs(platform.scheduler.cancelThrows)
                .hasSuppressedException(TestModules.failure);

        assertThat(platform.scheduler.entries)
                .allSatisfy(entry -> assertThat(entry.cancelled).isTrue());
        assertThat(TestModules.SHUT_DOWN).containsExactly("first");
        assertThat(TestModPlatforms.RELEASED).containsExactly("working");
        assertThat(runtime.capabilities().find(TestModPlatforms.Greeter.class)).isEmpty();
        PlayerInfo late = platform.players.join("Late");
        platform.connectedPublisher.publish(new PlayerJoined(late));
        assertThat(platform.playerData.get(late.id(), "session.last-seen")).isEmpty();
    }

    @Test
    void aRollbackThatFailsHidesNothingAndSkipsNoRelease() {
        TestModPlatforms.releaseFails = new OutOfMemoryError("release");
        TestModPlatforms.RELEASED.clear();
        try {
            platform.mods.loaded.add(TestModPlatforms.BROKEN);
            runtime.setup();

            assertThatThrownBy(runtime::start).isSameAs(TestModPlatforms.releaseFails);

            assertThat(TestModPlatforms.RELEASED).containsExactly("broken");
            assertThat(platform.log.lines)
                    .anyMatch(line -> line.contains("Integration with Test:Broken failed")
                            && line.contains("at/example/MissingApi"));
        } finally {
            TestModPlatforms.releaseFails = null;
        }
    }

    @Test
    void aTaskThatAlwaysFailsIsLoggedOnce() {
        platform.playerData.flushThrows = new IllegalStateException("disk");
        runtime.setup();
        runtime.start();

        for (int i = 0; i < 3; i++) {
            platform.scheduler.runAll();
        }

        assertThat(platform.playerData.flushes).isEqualTo(3);
        assertThat(platform.log.lines).filteredOn(line -> line.contains("disk")).hasSize(1);
    }

    @Test
    void aTaskThatThrowsAnErrorIsLoggedAndDoesNotEscape() {
        platform.playerData.flushFails = new AssertionError("disk");
        runtime.setup();
        runtime.start();

        assertThatCode(platform.scheduler::runAll).doesNotThrowAnyException();

        assertThat(platform.log.lines).anyMatch(line -> line.startsWith("ERROR") && line.contains("disk"));
    }

    @Test
    void listenersOfOtherModsHearNothingAfterShutdown() {
        runtime.setup();
        PlayerInfo admin = platform.players.join("Admin");
        var joined = new ArrayList<PlayerJoined>();
        ControlCoreApi.get().events().subscribe(PlayerJoined.class, joined::add);

        runtime.shutdown();
        platform.connectedPublisher.publish(new PlayerJoined(admin));

        assertThat(joined).isEmpty();
    }

    @Test
    void everyShutdownStepThatThrowsLeavesTheOthersToRun() {
        platform.mods.loaded.add(TestModPlatforms.WORKING);
        TestModules.failure = new AssertionError("module");
        TestModules.SHUT_DOWN.clear();
        TestModPlatforms.RELEASED.clear();
        TestModPlatforms.workingReleaseFails = new AssertionError("release");
        try {
            runtime.setup();
            runtime.start();
            platform.scheduler.cancelThrows = new AssertionError("cancel");
            platform.playerData.flushThrows = new IllegalStateException("flush");

            runtime.shutdown();

            assertThat(platform.scheduler.entries)
                    .allSatisfy(entry -> assertThat(entry.cancelled).isTrue());
            assertThat(TestModules.SHUT_DOWN).containsExactly("first");
            assertThat(TestModPlatforms.RELEASED).containsExactly("working");
            for (String failed : new String[] {"cancel", "flush", "module", "release"}) {
                assertThat(platform.log.lines).anyMatch(line -> line.startsWith("ERROR") && line.contains(failed));
            }
        } finally {
            TestModPlatforms.workingReleaseFails = null;
        }
    }

    @Test
    void aLogThatThrowsSkipsNoRollbackAndNoCleanUp() {
        TestModPlatforms.releaseFails = new AssertionError("release");
        TestModPlatforms.RELEASED.clear();
        TestModules.failure = new AssertionError("module");
        TestModules.SHUT_DOWN.clear();
        try {
            platform.mods.loaded.add(TestModPlatforms.BROKEN);
            runtime.setup();
            platform.log.onError = () -> {
                throw new IllegalStateException("log is closed");
            };

            runtime.start();
            assertThat(TestModPlatforms.RELEASED).containsExactly("broken");

            runtime.shutdown();
            assertThat(TestModules.SHUT_DOWN).containsExactly("first");
        } finally {
            platform.log.onError = () -> {};
            TestModPlatforms.releaseFails = null;
        }
    }

    @Test
    void aFatalFirstErrorStaysAheadOfAFatalRollback() {
        Error before = TestModPlatforms.brokenWith;
        TestModPlatforms.brokenWith = new OutOfMemoryError("first");
        TestModPlatforms.releaseFails = new InternalError("second");
        try {
            platform.mods.loaded.add(TestModPlatforms.BROKEN);
            runtime.setup();

            assertThatThrownBy(runtime::start)
                    .isSameAs(TestModPlatforms.brokenWith)
                    .hasSuppressedException(TestModPlatforms.releaseFails);
        } finally {
            TestModPlatforms.brokenWith = before;
            TestModPlatforms.releaseFails = null;
        }
    }

    @Test
    void aLogThatThrowsAfterAnIntegrationSkipsNothing() {
        platform.mods.loaded.add(TestModPlatforms.WORKING);
        platform.playerData.flushes = 0;
        runtime.setup();
        platform.log.onInfo = () -> {
            throw new IllegalStateException("log is closed");
        };

        runtime.start();
        platform.log.onInfo = () -> {};
        platform.scheduler.runAll();

        assertThat(runtime.capabilities().find(TestModPlatforms.Greeter.class)).isPresent();
        assertThat(platform.playerData.flushes).isPositive();
    }
}
