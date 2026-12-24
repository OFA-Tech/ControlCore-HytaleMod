package net.ofatech.controlcore.application.clashes;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.domain.event.ServerStarted;

@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class LogClashesOnStart implements ModEventHandler<ServerStarted> {

    private final ClashesService clashes;

    public LogClashesOnStart(ClashesService clashes) {
        this.clashes = clashes;
    }

    @Override
    public Class<ServerStarted> eventType() {
        return ServerStarted.class;
    }

    @Override
    public void handle(ServerStarted event) {
        clashes.serverStarted();
    }
}
