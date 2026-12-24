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
public final class ShortcutRemoveCommand implements ModCommand {

    private final ShortcutService shortcuts;
    private final Texts texts;

    public ShortcutRemoveCommand(ShortcutService shortcuts, Texts texts) {
        this.shortcuts = shortcuts;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-shortcut-remove")
                .description("Remove a command button from Home")
                .arg("name", ArgType.STRING, "The button's name (see /cc-shortcuts)");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        String name = ShortcutService.unquoted(context.string("name"));
        return shortcuts
                .remove(name, who)
                .map(done -> Reply.of(
                        texts.forSender(context.sender()).t("controlcore.hub.shortcut.removed", "name", name)));
    }
}
