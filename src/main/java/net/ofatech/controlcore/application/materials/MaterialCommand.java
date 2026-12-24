package net.ofatech.controlcore.application.materials;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.ValueKind;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class MaterialCommand implements ModCommand {

    private final MaterialService materials;
    private final Texts texts;

    public MaterialCommand(MaterialService materials, Texts texts) {
        this.materials = materials;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-material")
                .description("Show a material, its values and its items")
                .arg("id", ArgType.STRING, "The material's id, for example controlcore:iron");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<Material> found = materials.find(context.string("id"));
        if (found.isEmpty()) {
            return MaterialService.unknown(context.string("id"));
        }
        Material material = found.get();
        Translator tr = texts.forSender(context.sender());
        MaterialWords words = new MaterialWords(materials, tr);
        List<String> lines = new ArrayList<>();
        lines.add(words.name(material) + " (" + material.id() + "), " + words.type(material.type()));
        for (ValueKind kind : materials.kinds()) {
            lines.add("- " + tr.translate(kind.name()) + " (" + kind.id() + "): " + words.value(material, kind));
        }
        for (String form : materials.forms(material.id())) {
            lines.add("- " + form + ": " + String.join(", ", materials.items(material.id(), form)));
        }
        List<String> liquids = materials.liquids(material.id());
        if (!liquids.isEmpty()) {
            lines.add("- " + tr.t("controlcore.materials.liquids") + ": " + String.join(", ", liquids));
        }
        return Result.success(Reply.of(String.join("\n", lines)));
    }
}
