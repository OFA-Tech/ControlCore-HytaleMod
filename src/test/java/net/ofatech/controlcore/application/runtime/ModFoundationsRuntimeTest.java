package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.PlayerDataApi;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import org.junit.jupiter.api.Test;

class ModFoundationsRuntimeTest extends RuntimeTestBase {

    @Test
    void modsKeepTheirOwnValuesPerPlayer() {
        runtime.setup();
        runtime.start();
        PlayerInfo ana = platform.players.join("Ana");
        PlayerInfo bo = platform.players.join("Bo");
        PlayerDataApi data = ControlCoreApi.get().playerData();

        data.put(ana.id(), "helixcore", "genome", "{\"a\":1}");
        data.put(ana.id(), "othermod", "genome", "theirs");

        assertThat(data.get(ana.id(), "helixcore", "genome")).contains("{\"a\":1}");
        assertThat(data.get(ana.id(), "othermod", "genome")).contains("theirs");
        assertThat(data.get(bo.id(), "helixcore", "genome")).isEmpty();
        assertThat(platform.playerData.get(ana.id(), "mod:helixcore:genome")).contains("{\"a\":1}");

        data.remove(ana.id(), "helixcore", "genome");

        assertThat(data.get(ana.id(), "helixcore", "genome")).isEmpty();
        assertThat(data.get(ana.id(), "othermod", "genome")).contains("theirs");
    }

    @Test
    void whatAModStoredStaysForAnyTimeWhenThatModIsNotInstalledAndComesBackWithIt() {
        runtime.setup();
        runtime.start();
        PlayerInfo ana = platform.players.join("Ana");
        PlayerDataApi data = ControlCoreApi.get().playerData();
        data.put(ana.id(), "moons", "phase", "full");
        data.put(ana.id(), "moons", "bonds", "{\"a\":");

        platform.clock.now = platform.clock.now.plus(java.time.Duration.ofDays(400));
        platform.scheduler.runAll();
        platform.connectedPublisher.publish(new net.ofatech.controlcore.domain.event.PlayerLeft(ana));
        platform.players.leave(ana);
        PlayerInfo back = platform.players.join("Ana");
        platform.connectedPublisher.publish(new net.ofatech.controlcore.domain.event.PlayerJoined(back));
        data.removeAll("othermod", ana.id());

        assertThat(data.get(back.id(), "moons", "phase")).contains("full");
        assertThat(data.get(back.id(), "moons", "bonds")).contains("{\"a\":");
    }

    @Test
    @SuppressWarnings("deprecation")
    void oneCallErasesWhatEveryModStoredAboutAPlayer() {
        runtime.setup();
        runtime.start();
        PlayerInfo ana = platform.players.join("Ana");
        PlayerInfo bo = platform.players.join("Bo");
        PlayerDataApi data = ControlCoreApi.get().playerData();
        data.put(ana.id(), "helixcore", "genome", "a");
        data.put(ana.id(), "othermod", "homes", "b");
        data.put(bo.id(), "helixcore", "genome", "c");
        platform.playerData.put(ana.id(), "players.death-rule", "keep");

        data.removeAll(ana.id());

        assertThat(data.keys(ana.id(), "helixcore")).isEmpty();
        assertThat(data.keys(ana.id(), "othermod")).isEmpty();
        assertThat(data.get(bo.id(), "helixcore", "genome")).contains("c");
        assertThat(platform.playerData.get(ana.id(), "players.death-rule")).contains("keep");
        assertThat(platform.playerData.flushes).isPositive();
    }

    @Test
    void aModIdCannotReachAnotherModsKeysOrControlCoresOwn() {
        runtime.setup();
        runtime.start();
        PlayerInfo ana = platform.players.join("Ana");
        PlayerDataApi data = ControlCoreApi.get().playerData();

        assertThatThrownBy(() -> data.put(ana.id(), "a:b", "key", "x")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> data.put(ana.id(), " ", "key", "x")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> data.get(ana.id(), "helixcore", "")).isInstanceOf(DomainException.class);
    }

    @Test
    void modsAskWhetherAPlayerHasAPermissionNode() {
        runtime.setup();
        runtime.start();
        PlayerInfo ana = platform.players.join("Ana");
        platform.deniedNodes.add("helixcore.admin");

        assertThat(ControlCoreApi.get().permissions().has(ana.id(), "helixcore.use"))
                .isTrue();
        assertThat(ControlCoreApi.get().permissions().has(ana.id(), "helixcore.admin"))
                .isFalse();
    }
}
