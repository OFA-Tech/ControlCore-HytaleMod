package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsPermissions;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class ForgetCommand implements ModCommand {

    private final PlayerCommands commands;
    private final SettingPermissionPolicy policy;

    public ForgetCommand(PlayerCommands commands, SettingPermissionPolicy policy) {
        this.commands = commands;
        this.policy = policy;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-forget")
                .permission(SettingsPermissions.ADMIN)
                .description("Delete everything moderation keeps about a player (admins only)")
                .arg("player", ArgType.STRING, "Name or UUID of the player")
                .optionalArg("confirm", ArgType.STRING, "Type confirm");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        PlayerInfo sender = context.sender().player().orElse(null);
        if (sender != null && !policy.isAdmin(sender.id())) {
            return commands.onPlayer(context, (view, id) -> view.forget(id));
        }
        if (!"confirm"
                .equalsIgnoreCase(context.arg("confirm")
                        .map(String.class::cast)
                        .orElse("")
                        .strip())) {
            return Result.failure(
                    Error.validation(
                            "Moderation.Confirm",
                            Text.key(
                                    "controlcore.moderation.forget_confirm_command",
                                    "This can't be undone, and backups may still hold the records. Add --confirm=confirm to go ahead.")));
        }
        return commands.onPlayer(context, (view, id) -> view.forget(id));
    }
}
