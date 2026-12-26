package net.ofatech.controlcore.application.guide;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.controlpanel.ControlPanelService;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

/** /cc-guide: opens the Guide tab. */
@AutoService(ModCommand.class)
public final class GuideCommand implements ModCommand {

    private final GuideCommands commands;

    public GuideCommand(GuideService guide, ControlPanelService panel, Texts texts) {
        this.commands = new GuideCommands(guide, panel, texts);
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-guide")
                .description("Open the Guide that mods add")
                .requirePlayer();
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return commands.open(context);
    }
}
