package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class ShortcutAddCommand implements ModCommand {

    private final ShortcutService shortcuts;
    private final Texts texts;

    public ShortcutAddCommand(ShortcutService shortcuts, Texts texts) {
        this.shortcuts = shortcuts;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-shortcut-add")
                .description("Add a button to Home that runs a command as the admin who presses it")
                .arg("name", ArgType.STRING, "The text on the button, in quotes if it has spaces")
                .arg("command", ArgType.STRING, "The command it runs, in quotes if it has spaces")
                .optionalArg("confirm", ArgType.BOOLEAN, "true asks for a second press");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        return ShortcutService.typed(
                        context.string("name"),
                        context.string("command"),
                        context.arg("confirm").map(Boolean.class::cast).orElse(false))
                .flatMap(shortcut -> shortcuts
                        .add(shortcut, who)
                        .map(done -> Reply.of(texts.forSender(context.sender())
                                .t("controlcore.hub.shortcut.added", "name", shortcut.name()))));
    }
}
