package net.ofatech.controlcore.application.links;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.LinkStatus;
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
public final class LinksCommand implements ModCommand {

    private final LinksService links;
    private final Texts texts;

    public LinksCommand(LinksService links, Texts texts) {
        this.links = links;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-links").description("List the links between mods and why one is off");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!links.maySee(who)) {
            return Result.failure(Error.forbidden(
                    "Links.Forbidden",
                    Text.key("controlcore.errors.links.forbidden", "Only admins can see the links between mods.")));
        }
        List<LinkStatus> all = links.list(who);
        if (all.isEmpty()) {
            return Result.success(Reply.of(tr.t("controlcore.links.none")));
        }
        List<String> lines = new ArrayList<>();
        lines.add(tr.t("controlcore.links.header"));
        all.forEach(status -> lines.add("- " + links.line(status, tr)));
        return Result.success(Reply.of(String.join("\n", lines)));
    }
}
