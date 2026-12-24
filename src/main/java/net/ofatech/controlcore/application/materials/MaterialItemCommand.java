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
public final class MaterialItemCommand implements ModCommand {

    private final MaterialService materials;
    private final Texts texts;

    public MaterialItemCommand(MaterialService materials, Texts texts) {
        this.materials = materials;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-material-item")
                .description("Choose the item that machines make of a material")
                .arg("id", ArgType.STRING, "The material's id, for example controlcore:iron")
                .arg("form", ArgType.STRING, "The form, for example bar")
                .arg("item", ArgType.STRING, "One of the items /cc-material lists");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return materials
                .setPreferredItem(
                        context.string("id"),
                        context.string("form"),
                        context.string("item"),
                        context.sender().player().map(PlayerInfo::id))
                .map(done -> Reply.of(texts.forSender(context.sender())
                        .t(
                                "controlcore.materials.item_now",
                                "item",
                                materials
                                        .preferredItem(context.string("id"), context.string("form"))
                                        .orElse("-"))));
    }
}
