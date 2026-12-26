package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class ForgetCommand implements ModCommand {

    private final PlayerCommands commands;

    public ForgetCommand(PlayerCommands commands) {
        this.commands = commands;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-forget")
                .description("Delete everything moderation keeps about a player (admins only)")
                .arg("player", ArgType.STRING, "Name or UUID of the player");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return commands.onPlayer(context, (view, id) -> view.forget(id));
    }
}
