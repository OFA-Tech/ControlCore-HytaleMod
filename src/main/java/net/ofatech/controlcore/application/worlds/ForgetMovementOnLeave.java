package net.ofatech.controlcore.application.worlds;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.domain.event.PlayerLeft;

@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class ForgetMovementOnLeave implements ModEventHandler<PlayerLeft> {

    private final WorldsService worlds;

    public ForgetMovementOnLeave(WorldsService worlds) {
        this.worlds = worlds;
    }

    @Override
    public Class<PlayerLeft> eventType() {
        return PlayerLeft.class;
    }

    @Override
    public void handle(PlayerLeft event) {
        worlds.left(event.player().id());
    }
}
