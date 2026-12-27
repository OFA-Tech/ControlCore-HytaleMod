package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.game.PlayerWorlds;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.Test;

class CurrentWorldsRuntimeTest {

    @Test
    void aPlayerAlreadyOnlineAtStartHasAWorld() throws ReflectiveOperationException {
        FakePlatform platform = new FakePlatform();
        PlayerInfo alice = platform.players.join("Alice");
        platform.tuning.worlds.put(alice.id(), "nether");
        ModRuntime runtime = new ModRuntime(platform, RuntimeTestBase.class.getClassLoader());
        try {
            runtime.setup();
            runtime.start();

            var field = ModRuntime.class.getDeclaredField("injector");
            field.setAccessible(true);
            PlayerWorlds worlds = ((Injector) field.get(runtime)).get(PlayerWorlds.class);
            assertThat(worlds.of(alice.id())).contains("nether");

            worlds.entered(alice.id(), "the_end");
            worlds.found(alice.id(), "nether");
            assertThat(worlds.of(alice.id())).contains("the_end");
        } finally {
            runtime.shutdown();
        }
    }
}
