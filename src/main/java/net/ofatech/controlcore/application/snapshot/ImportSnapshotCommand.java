package net.ofatech.controlcore.application.snapshot;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class ImportSnapshotCommand implements ModCommand {

    private final TemplateService templates;
    private final Texts texts;

    public ImportSnapshotCommand(TemplateService templates, Texts texts) {
        this.templates = templates;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-snapshot-import")
                .description("Show what a file in the imports folder would bring, then save it as a snapshot")
                .arg("file", ArgType.STRING, "The file's name, without .cc-template.json")
                .optionalArg("name", ArgType.STRING, "Name of the new snapshot")
                .optionalArg("confirm", ArgType.STRING, "yes to save it");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        String file = context.string("file");
        String name = context.arg("name").map(Object::toString).orElse("");
        if (context.arg("confirm").map(Object::toString).orElse("").equalsIgnoreCase("yes")) {
            return templates
                    .importFile(file, name, SnapshotCommands.who(context), SnapshotCommands.actor(context))
                    .map(saved -> Reply.of(tr.t("controlcore.templates.imported", "name", saved)));
        }
        return templates.preview(file, SnapshotCommands.who(context), tr).map(preview -> {
            StringBuilder text =
                    new StringBuilder(tr.t("controlcore.templates.header", "file", file, "count", preview.changes()));
            preview.lines().forEach(line -> text.append('\n').append(line));
            if (preview.skipped() > 0) {
                text.append('\n').append(tr.t("controlcore.snapshots.preview.skipped", "count", preview.skipped()));
            }
            text.append('\n').append(tr.t("controlcore.templates.confirm", "file", file));
            return Reply.of(text.toString());
        });
    }
}
