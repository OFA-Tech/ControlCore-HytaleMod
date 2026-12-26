package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class MovementCommand implements ModCommand {

    private final PlayerCommands commands;

    public MovementCommand(PlayerCommands commands) {
        this.commands = commands;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-movement")
                .description("Show a player's speed and jump: the admin's value, the factors from mods and the result")
                .arg("player", ArgType.STRING, "Name or UUID of an online player");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return commands.onPlayer(
                context,
                (view, id) ->
                        CompletableFuture.completedFuture(view.movement(id).map(lines -> String.join("\n", lines))));
    }
}
