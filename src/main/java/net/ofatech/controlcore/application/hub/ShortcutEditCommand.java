package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class ShortcutEditCommand implements ModCommand {

    private final ShortcutService shortcuts;
    private final Texts texts;

    public ShortcutEditCommand(ShortcutService shortcuts, Texts texts) {
        this.shortcuts = shortcuts;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-shortcut-edit")
                .description("Change a command button on Home")
                .arg("name", ArgType.STRING, "The button's name now (see /cc-shortcuts)")
                .arg("command", ArgType.STRING, "The command it runs, in quotes if it has spaces")
                .optionalArg("rename", ArgType.STRING, "A new name")
                .optionalArg("confirm", ArgType.BOOLEAN, "true asks for a second press");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!shortcuts.mayManage(who)) {
            return Result.failure(ShortcutService.forbidden());
        }
        String name = ShortcutService.unquoted(context.string("name"));
        Optional<Shortcut> now = shortcuts.find(name, who);
        if (now.isEmpty()) {
            return ShortcutService.unknown(name);
        }
        return ShortcutService.typed(
                        context.arg("rename")
                                .map(String.class::cast)
                                .orElse(now.get().name()),
                        context.string("command"),
                        context.arg("confirm")
                                .map(Boolean.class::cast)
                                .orElse(now.get().confirm()))
                .flatMap(changed -> shortcuts
                        .edit(name, changed, who)
                        .map(done -> Reply.of(texts.forSender(context.sender())
                                .t("controlcore.hub.shortcut.changed", "name", changed.name()))));
    }
}
