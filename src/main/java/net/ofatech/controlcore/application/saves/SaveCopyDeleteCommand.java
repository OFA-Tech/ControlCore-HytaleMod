package net.ofatech.controlcore.application.saves;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class SaveCopyDeleteCommand implements ModCommand {

    private final SaveAdmin saves;
    private final Texts texts;

    public SaveCopyDeleteCommand(SaveAdmin saves, Texts texts) {
        this.saves = saves;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-save-copy-delete")
                .description("Delete a copy made before a save was upgraded")
                .arg("copy", ArgType.STRING, "The copy's id, as /cc-saves lists it")
                .arg("confirm", ArgType.STRING, "Type confirm");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        var who = context.sender().player().map(PlayerInfo::id);
        if (!saves.mayManage(who)) {
            return Result.failure(SaveAdmin.forbidden());
        }
        if (!"confirm".equalsIgnoreCase(context.string("confirm").strip())) {
            return Result.failure(Error.validation(
                    "Saves.Confirm",
                    Text.key("controlcore.errors.saves.confirm", "Type confirm after the copy's id to delete it.")));
        }
        return saves.deleteCopy(context.string("copy").strip(), who, texts.forSender(context.sender()))
                .map(Reply::of);
    }
}
