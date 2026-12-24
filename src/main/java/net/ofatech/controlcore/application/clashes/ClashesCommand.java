package net.ofatech.controlcore.application.clashes;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.Clash;
import net.ofatech.controlcore.application.component.ModCommand;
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
public final class ClashesCommand implements ModCommand {

    private final ClashesService clashes;
    private final Texts texts;

    public ClashesCommand(ClashesService clashes, Texts texts) {
        this.clashes = clashes;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-clashes")
                .description("List what more than one mod added under the same id, and whose is used");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!clashes.maySee(who)) {
            return Result.failure(Error.forbidden(
                    "Clashes.Forbidden",
                    Text.key("controlcore.errors.clashes.forbidden", "Only admins can see clashes between mods.")));
        }
        List<Clash> found = clashes.list(who);
        if (found.isEmpty()) {
            return Result.success(Reply.of(tr.t("controlcore.clashes.none")));
        }
        List<String> lines = new ArrayList<>();
        lines.add(tr.t("controlcore.clashes.header"));
        found.forEach(clash -> lines.add("- " + tr.translate(clash.tableName()) + ", " + clashes.describe(clash, tr)));
        return Result.success(Reply.of(String.join("\n", lines)));
    }
}
