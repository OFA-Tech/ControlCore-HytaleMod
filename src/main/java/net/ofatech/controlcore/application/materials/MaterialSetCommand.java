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
public final class MaterialSetCommand implements ModCommand {

    private final MaterialService materials;
    private final Texts texts;

    public MaterialSetCommand(MaterialService materials, Texts texts) {
        this.materials = materials;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-material-set")
                .description("Set a material's value for this server")
                .arg("id", ArgType.STRING, "The material's id, for example controlcore:iron")
                .arg("value", ArgType.STRING, "The kind of value, for example controlcore:density")
                .arg("number", ArgType.DECIMAL, "The number, above 0, in the unit /cc-material shows");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return materials
                .setValue(
                        context.string("id"),
                        context.string("value"),
                        (Double) context.arg("number").orElseThrow(),
                        context.sender().player().map(PlayerInfo::id))
                .map(done -> Reply.of(new MaterialWords(materials, texts.forSender(context.sender()))
                        .line(context.string("id"), context.string("value"))));
    }
}
