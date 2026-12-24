package net.ofatech.controlcore.application.claims;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.domain.event.PlayerJoined;

@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class AdminModeOffOnJoin implements ModEventHandler<PlayerJoined> {

    private final ClaimService claims;

    public AdminModeOffOnJoin(ClaimService claims) {
        this.claims = claims;
    }

    @Override
    public Class<PlayerJoined> eventType() {
        return PlayerJoined.class;
    }

    @Override
    public void handle(PlayerJoined event) {
        claims.joined(event.player().id());
    }
}
