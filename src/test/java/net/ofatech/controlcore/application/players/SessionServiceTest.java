package net.ofatech.controlcore.application.players;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import net.ofatech.controlcore.application.automation.SessionService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.fakes.FakeClock;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.Test;

class SessionServiceTest {

    @Test
    void aJoinWhoseSaveFailsStillCountsAsOnline() {
        FakePlatform platform = new FakePlatform();
        SessionService sessions = new SessionService(
                platform.playerData,
                platform.players,
                new FakeClock(),
                player -> PlayerContext.Context.UNKNOWN,
                null,
                new net.ofatech.controlcore.fakes.FakePlayerContext());
        PlayerInfo bob = new PlayerInfo(new PlayerId(UUID.randomUUID()), "Bob");
        platform.playerData.putThrows = new IllegalStateException("disk");

        assertThatThrownBy(() -> sessions.joined(bob)).hasMessage("disk");
        platform.playerData.putThrows = null;

        assertThat(sessions.left(bob)).isTrue();
    }

    @Test
    void theRememberedWorldFollowsTheSession() {
        var worlds = new net.ofatech.controlcore.application.automation.CurrentWorlds();
        var platform = new net.ofatech.controlcore.fakes.FakePlatform();
        var sessions = new SessionService(
                platform.playerData,
                platform.players,
                new FakeClock(),
                player -> PlayerContext.Context.UNKNOWN,
                null,
                worlds);
        PlayerInfo bob = new PlayerInfo(new PlayerId(UUID.randomUUID()), "Bob");
        sessions.joined(bob);

        sessions.enteredWorld(bob.id(), "nether");
        sessions.enteredWorld(bob.id(), "the_end");
        assertThat(worlds.of(bob.id())).contains("the_end");

        sessions.left(bob);
        assertThat(worlds.of(bob.id())).isEmpty();
    }
}
