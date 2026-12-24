package net.ofatech.controlcore.application.materials;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class MaterialsCommand implements ModCommand {

    private final MaterialService materials;
    private final Texts texts;

    public MaterialsCommand(MaterialService materials, Texts texts) {
        this.materials = materials;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-materials")
                .description("List the materials all mods share")
                .optionalArg("search", ArgType.STRING, "Part of a name or id, or a symbol");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        MaterialWords words = new MaterialWords(materials, tr);
        List<Material> found =
                words.find(context.arg("search").map(String.class::cast).orElse(""));
        if (found.isEmpty()) {
            return Result.success(Reply.of(tr.translate(Text.key("controlcore.materials.none", "No material fits."))));
        }
        String lines = found.stream()
                .limit(MaterialWords.MOST)
                .map(material -> "- " + words.name(material) + " (" + material.id() + ")")
                .collect(Collectors.joining("\n"));
        return Result.success(Reply.of(
                found.size() <= MaterialWords.MOST
                        ? lines
                        : lines + "\n" + tr.translate(MaterialWords.more(found.size()))));
    }
}
