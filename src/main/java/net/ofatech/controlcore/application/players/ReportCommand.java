package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

/** /cc-report <player> <reason>: file a report about a player. The reported player is never told. */
@AutoService(ModCommand.class)
public final class ReportCommand implements ModCommand {

    private final PlayerCommands commands;

    public ReportCommand(PlayerCommands commands) {
        this.commands = commands;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-report")
                .description(
                        "Report a player to staff (spam, abuse, cheating, griefing or other). The reported player is not told.")
                .arg("player", ArgType.STRING, "Name or UUID of the player")
                .arg("reason", ArgType.GREEDY_STRING, "A reason, then optional free text up to 200 characters");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return commands.onPlayer(context, (view, id) -> {
            String reason = context.string("reason");
            int space = reason.indexOf(' ');
            String fixed = space < 0 ? reason : reason.substring(0, space);
            String text = space < 0 ? "" : reason.substring(space + 1).strip();
            return view.report(id, fixed, text);
        });
    }
}
