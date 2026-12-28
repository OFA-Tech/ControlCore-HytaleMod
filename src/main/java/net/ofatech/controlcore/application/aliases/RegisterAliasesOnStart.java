package net.ofatech.controlcore.application.aliases;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.domain.event.ServerStarted;

@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class RegisterAliasesOnStart implements ModEventHandler<ServerStarted> {

    private final AliasService aliases;

    public RegisterAliasesOnStart(AliasService aliases) {
        this.aliases = aliases;
    }

    @Override
    public Class<ServerStarted> eventType() {
        return ServerStarted.class;
    }

    @Override
    public void handle(ServerStarted event) {
        aliases.sync();
    }
}
