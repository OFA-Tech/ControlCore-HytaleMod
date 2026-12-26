package net.ofatech.controlcore.application.guide;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.controlpanel.ControlPanelService;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

/** /cc-guide-bookmarks: lists your bookmarks. */
@AutoService(ModCommand.class)
public final class GuideBookmarksCommand implements ModCommand {

    private final GuideCommands commands;

    public GuideBookmarksCommand(GuideService guide, ControlPanelService panel, Texts texts) {
        this.commands = new GuideCommands(guide, panel, texts);
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-guide-bookmarks")
                .description("List your bookmarks in the Guide")
                .requirePlayer();
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return commands.bookmarks(context);
    }
}
