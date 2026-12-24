package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.server.SlowdownState;
import net.ofatech.controlcore.domain.ports.system.ServerHealth.WorldHealth;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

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
        platform.health.worlds.add(new WorldHealth("default", 0, 10, 30, 100, true, false));
        platform.health.worlds.add(new WorldHealth("other", 1, 10, 30, 100, true, true));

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
        platform.load.view = 8;
        platform.load.spawning.put("default", false);
        platform.slowdown.state = new SlowdownState(12, 8, 10, List.of("default"));
        FakePlatform server = new FakePlatform();
        server.load = platform.load;
        server.slowdown = platform.slowdown;
        next = new ModRuntime(server, SlowdownRuntimeTest.class.getClassLoader());

        runtime.shutdown();
        platform.load.view = 8;
        platform.load.spawning.put("default", false);
        platform.slowdown.state = new SlowdownState(12, 8, 10, List.of("default"));
        next.setup();
        next.start();

        assertThat(server.load.view).isEqualTo(12);
        assertThat(server.load.spawning).containsEntry("default", true);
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
    void aStopBetweenWritingItDownAndChangingItStillRestoresTheOldValue() {
        lag();
        platform.slowdown.state = new SlowdownState(12, 8, 10, List.of());

        runtime.shutdown();

        assertThat(platform.load.view).isEqualTo(12);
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

    private void lag() {
        tps(10, 30);
        pass(Duration.ofSeconds(70));
    }

    private void tps(int now, int target) {
        platform.health.worlds.clear();
        platform.health.worlds.add(new WorldHealth("default", 1, 10, target, 1000.0 / now, true, false));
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
}
