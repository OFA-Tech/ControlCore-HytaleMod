package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class TpaHereCommand implements ModCommand {

    private final TeleportRequestService requests;
    private final Texts texts;

    public TpaHereCommand(TeleportRequestService requests, Texts texts) {
        this.requests = requests;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-tpahere")
                .description("Ask a player to teleport to you")
                .arg("player", ArgType.STRING, "Player name");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return TeleportCommands.ask(requests, texts, context, true);
    }
}
