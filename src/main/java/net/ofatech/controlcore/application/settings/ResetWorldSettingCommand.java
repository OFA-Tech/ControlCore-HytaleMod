package net.ofatech.controlcore.application.settings;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Resets a world default for a layered player setting ([call] {@code cc-reset-world}).
 * Only the holder of the setting's edit permission may do it; the console always may.
 */
@AutoService(ModCommand.class)
public final class ResetWorldSettingCommand implements ModCommand {

    private final SettingsRegistry settings;
    private final SettingPermissionPolicy permissions;
    private final Texts texts;
    private final Log log;

    public ResetWorldSettingCommand(
            SettingsRegistry settings, SettingPermissionPolicy permissions, Texts texts, Log log) {
        this.settings = settings;
        this.permissions = permissions;
        this.texts = texts;
        this.log = log;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-reset-world")
                .description("Remove a world default for a layered player setting")
                .arg("id", ArgType.STRING, "Setting id, for example homes:show-hints")
                .arg("world", ArgType.STRING, "World whose default to remove");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> sender = context.sender().player().map(PlayerInfo::id);
        String idText = context.string("id");
        Result<Void> may = permissions.mayChangeLayer(sender);
        if (may.isFailure()) {
            return Result.failure(may.error());
        }
        return SettingId.parse(idText)
                .flatMap(id -> settings.definition(id)
                        .map(definition -> settings.resetWorld(id, context.string("world")))
                        .orElseGet(() -> Result.failure(Error.notFound(
                                "Settings.UnknownSetting",
                                Text.key("controlcore.errors.settings.unknown_setting", "There is no setting {id}.")
                                        .with("id", id)))))
                .onSuccess(snapshot -> log.info(context.sender().name() + " reset the world default of "
                        + snapshot.definition().id()))
                .map(snapshot -> Reply.of(SettingsText.changed(tr(context), snapshot)));
    }

    private Translator tr(CommandContext context) {
        return texts.forSender(context.sender());
    }
}
