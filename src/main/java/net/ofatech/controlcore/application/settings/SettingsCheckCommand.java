package net.ofatech.controlcore.application.settings;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.saves.SaveAdmin;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class SettingsCheckCommand implements ModCommand {

    private final SettingsCheck check;
    private final SaveAdmin saves;
    private final Texts texts;

    public SettingsCheckCommand(SettingsCheck check, SaveAdmin saves, Texts texts) {
        this.check = check;
        this.saves = saves;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-settings-check")
                .description("List unknown keys and wrong values in ControlCore's settings files; admins only");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!saves.mayManage(who)) {
            return Result.failure(Error.forbidden(
                    "Settings.Forbidden",
                    Text.key(
                            "controlcore.errors.settings.check_forbidden",
                            "Only admins can check the settings files.")));
        }
        return Result.success(Reply.later(check.checkLater().thenApply(found -> {
            // Asked again: the right can be taken away while the files are read.
            if (!saves.mayManage(who)) {
                return tr.t("controlcore.errors.settings.check_forbidden");
            }
            return found.total() == 0
                    ? tr.t("controlcore.settings_check.none")
                    : String.join("\n", check.describe(found, tr));
        })));
    }
}
