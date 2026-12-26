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

/** /cc-guide-search: the search of the Guide screen, answered in the chat. */
@AutoService(ModCommand.class)
public final class GuideSearchCommand implements ModCommand {

    private final GuideCommands commands;

    public GuideSearchCommand(GuideService guide, ControlPanelService panel, Texts texts) {
        this.commands = new GuideCommands(guide, panel, texts);
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-guide-search")
                .description("Search the Guide for what you can read")
                .arg("words", ArgType.GREEDY_STRING, "What to look for")
                .requirePlayer();
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return commands.search(context);
    }
}
