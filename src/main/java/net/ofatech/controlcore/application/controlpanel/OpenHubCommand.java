package net.ofatech.controlcore.application.controlpanel;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class OpenHubCommand implements ModCommand {

    private final ControlPanelService controlPanel;

    public OpenHubCommand(ControlPanelService controlPanel) {
        this.controlPanel = controlPanel;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-hub")
                .description("Open the hub with every page you may see")
                .optionalArg("page", ArgType.STRING, "Open this page, for example controlcore:mods")
                .requirePlayer();
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        PlayerId player = context.sender().player().orElseThrow().id();
        return context.arg("page")
                .map(page -> controlPanel.openPage(player, page.toString()))
                .orElseGet(() -> controlPanel.openBestFor(player))
                .map(opened -> Reply.none());
    }
}
