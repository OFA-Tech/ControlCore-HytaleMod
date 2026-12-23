package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.domain.event.PlayerEnteredWorld;

@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class PlayersOnWorldEnter implements ModEventHandler<PlayerEnteredWorld> {

    private final PlayersService players;

    public PlayersOnWorldEnter(PlayersService players) {
        this.players = players;
    }

    @Override
    public Class<PlayerEnteredWorld> eventType() {
        return PlayerEnteredWorld.class;
    }

    @Override
    public void handle(PlayerEnteredWorld event) {
        players.enteredWorld(event.player().id());
    }
}
