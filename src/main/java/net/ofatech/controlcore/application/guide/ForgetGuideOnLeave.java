package net.ofatech.controlcore.application.guide;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.domain.event.PlayerLeft;

/** A player who leaves is not kept in memory; the keys are saved already and are read again at the next ask. */
@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class ForgetGuideOnLeave implements ModEventHandler<PlayerLeft> {

    private final GuideLocks locks;

    public ForgetGuideOnLeave(GuideLocks locks) {
        this.locks = locks;
    }

    @Override
    public Class<PlayerLeft> eventType() {
        return PlayerLeft.class;
    }

    @Override
    public void handle(PlayerLeft event) {
        locks.forget(event.player().id());
    }
}
