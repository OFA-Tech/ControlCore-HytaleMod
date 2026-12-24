package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class ShortcutsCommand implements ModCommand {

    private final ShortcutService shortcuts;
    private final Texts texts;

    public ShortcutsCommand(ShortcutService shortcuts, Texts texts) {
        this.shortcuts = shortcuts;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-shortcuts").description("List the command buttons that admins have on Home");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!shortcuts.mayManage(who)) {
            return Result.failure(ShortcutService.forbidden());
        }
        Translator tr = texts.forSender(context.sender());
        List<Shortcut> all = shortcuts.list(who);
        return Result.success(Reply.of(
                all.isEmpty()
                        ? tr.t("controlcore.hub.shortcut.none")
                        : all.stream()
                                .map(shortcut -> "- " + shortcuts.describe(shortcut, tr))
                                .collect(Collectors.joining("\n"))));
    }
}
