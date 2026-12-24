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
public final class MaterialItemResetCommand implements ModCommand {

    private final MaterialService materials;
    private final Texts texts;

    public MaterialItemResetCommand(MaterialService materials, Texts texts) {
        this.materials = materials;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-material-item-reset")
                .description("Let machines make the default item of a material again")
                .arg("id", ArgType.STRING, "The material's id, for example controlcore:iron")
                .arg("form", ArgType.STRING, "The form, for example bar");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return materials
                .resetPreferredItem(
                        context.string("id"),
                        context.string("form"),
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
