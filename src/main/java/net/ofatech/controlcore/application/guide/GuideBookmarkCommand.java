package net.ofatech.controlcore.application.guide;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.controlpanel.ControlPanelService;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

/** /cc-guide-bookmark: bookmarks an entry you can read, or takes the bookmark off. */
@AutoService(ModCommand.class)
public final class GuideBookmarkCommand implements ModCommand {

    private final GuideCommands commands;

    public GuideBookmarkCommand(GuideService guide, ControlPanelService panel, Texts texts) {
        this.commands = new GuideCommands(guide, panel, texts);
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-guide-bookmark")
                .description("Bookmark an entry of the Guide, or take the bookmark off")
                .arg("entry", ArgType.GREEDY_STRING, "The title of an entry you can read")
                .requirePlayer();
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return commands.bookmark(context);
    }
}
