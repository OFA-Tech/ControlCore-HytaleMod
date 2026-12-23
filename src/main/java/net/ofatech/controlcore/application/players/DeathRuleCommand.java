package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class DeathRuleCommand implements ModCommand {

    private final PlayerCommands commands;

    public DeathRuleCommand(PlayerCommands commands) {
        this.commands = commands;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-death-rule")
                .description("Set what one player loses on death")
                .arg("player", ArgType.STRING, "Player name or UUID")
                .arg("rule", ArgType.STRING, "default, keep, drop or custom")
                .optionalArg(
                        "items",
                        ArgType.STRING,
                        "With custom: items lost, 0 to 100 (left out: as saved, or " + DeathRule.CUSTOM_START.items()
                                + ")")
                .optionalArg(
                        "wear",
                        ArgType.STRING,
                        "With custom: gear wear, 0 to 100 (left out: as saved, or " + DeathRule.CUSTOM_START.wear()
                                + ")");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return commands.reply(
                context,
                commands.view(context)
                        .setDeathRule(
                                context.string("player"),
                                context.string("rule"),
                                text(context, "items"),
                                text(context, "wear")));
    }

    private static Optional<String> text(CommandContext context, String name) {
        return context.arg(name).map(Object::toString);
    }
}
