package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class StrikeCommand implements ModCommand {
    private final PlayerCommands commands;

    public StrikeCommand(PlayerCommands commands) {
        this.commands = commands;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-strike")
                .description("Record a moderation warning for a player")
                .arg("player", ArgType.STRING, "Name or UUID of the player")
                .arg("reason", ArgType.GREEDY_STRING, "Warning reason, 1 to 200 characters");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return commands.reply(context, commands.view(context).warn(context.string("player"), context.string("reason")));
    }
}
