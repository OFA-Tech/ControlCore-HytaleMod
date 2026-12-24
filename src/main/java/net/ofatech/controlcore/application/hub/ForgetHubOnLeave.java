package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.domain.event.PlayerLeft;

@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class ForgetHubOnLeave implements ModEventHandler<PlayerLeft> {

    private final HubSessions sessions;

    public ForgetHubOnLeave(HubSessions sessions) {
        this.sessions = sessions;
    }

    @Override
    public Class<PlayerLeft> eventType() {
        return PlayerLeft.class;
    }

    @Override
    public void handle(PlayerLeft event) {
        sessions.forget(event.player().id());
    }
}
