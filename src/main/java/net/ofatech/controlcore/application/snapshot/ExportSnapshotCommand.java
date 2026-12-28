package net.ofatech.controlcore.application.snapshot;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class ExportSnapshotCommand implements ModCommand {

    private final TemplateService templates;
    private final Texts texts;

    public ExportSnapshotCommand(TemplateService templates, Texts texts) {
        this.templates = templates;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-snapshot-export")
                .description("Write a snapshot to a file for another server")
                .arg("name", ArgType.STRING, "The snapshot")
                .optionalArg(
                        "parts",
                        ArgType.STRING,
                        "Parts joined with +; settings need their mods, like config+settings:controlcore/homes");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return context.arg("parts")
                .map(asked -> SnapshotCommands.parts(asked.toString()))
                .orElseGet(() -> Result.success(SnapshotCommands.Selection.NONE))
                .flatMap(selection -> templates.export(
                        context.string("name"),
                        selection.parts(),
                        selection.mods(),
                        SnapshotCommands.who(context),
                        SnapshotCommands.actor(context)))
                .map(file ->
                        Reply.of(texts.forSender(context.sender()).t("controlcore.templates.exported", "file", file)));
    }
}
