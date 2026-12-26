package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class NoteCommand implements ModCommand {

    private final PlayerCommands commands;

    public NoteCommand(PlayerCommands commands) {
        this.commands = commands;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-note")
                .description("Write a staff note about a player (the player is not told)")
                .arg("player", ArgType.STRING, "Name or UUID of the player")
                .arg("text", ArgType.GREEDY_STRING, "The note, 1 to 500 characters");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return commands.onPlayer(context, (view, id) -> view.note(id, context.string("text")));
    }
}
