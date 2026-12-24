package net.ofatech.controlcore.application.materials;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class MaterialResetCommand implements ModCommand {

    private final MaterialService materials;
    private final Texts texts;

    public MaterialResetCommand(MaterialService materials, Texts texts) {
        this.materials = materials;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-material-reset")
                .description("Take this server's own value of a material back")
                .arg("id", ArgType.STRING, "The material's id, for example controlcore:iron")
                .arg("value", ArgType.STRING, "The kind of value, for example controlcore:density");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return materials
                .resetValue(
                        context.string("id"),
                        context.string("value"),
                        context.sender().player().map(PlayerInfo::id))
                .map(done -> Reply.of(new MaterialWords(materials, texts.forSender(context.sender()))
                        .line(context.string("id"), context.string("value"))));
    }
}
