package net.ofatech.controlcore.application.claims;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class ClaimsCommand implements ModCommand {

    private final ClaimDesk desk;
    private final Texts texts;

    public ClaimsCommand(ClaimDesk desk, Texts texts) {
        this.desk = desk;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-claims")
                .description("List your claims")
                .optionalArg("all", ArgType.BOOLEAN, "true lists every claim; admins only")
                .optionalArg("search", ArgType.STRING, "Part of a claim's or owner's name");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        boolean all =
                who.isEmpty() || context.arg("all").map(Boolean.class::cast).orElse(false);
        if (all && !desk.claims().mayManage(who)) {
            return Result.failure(ClaimDesk.onlyAdmins());
        }
        String search = context.arg("search").map(String.class::cast).orElse("");
        List<Claim> found = all ? desk.claims().all(who) : desk.claims().of(who.get(), who);
        List<String> lines = new ArrayList<>();
        if (who.isPresent() && !all) {
            lines.add(tr.t(
                    "controlcore.claims.chunks_used",
                    "used",
                    desk.used(who.get(), who),
                    "limit",
                    desk.claims().limit(who.get(), who)));
        }
        for (Claim claim : found) {
            if (!desk.matches(claim, search, tr)) {
                continue;
            }
            String line = desk.line(claim, tr);
            if (all) {
                List<String> marks = desk.marks(claim, who, tr);
                lines.add(marks.isEmpty() ? line : line + " (" + String.join(", ", marks) + ")");
            } else {
                lines.add(line);
                ClaimDesk.corners(claim).forEach(corners -> lines.add("  " + corners));
            }
        }
        if (found.isEmpty()) {
            lines.add(tr.t("controlcore.claims.no_claims"));
        }
        return Result.success(Reply.of(String.join("\n", lines)));
    }
}
