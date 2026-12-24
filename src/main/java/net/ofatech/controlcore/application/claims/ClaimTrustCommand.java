package net.ofatech.controlcore.application.claims;

import com.google.auto.service.AutoService;
import java.util.Arrays;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class ClaimTrustCommand implements ModCommand {

    private final ClaimDesk desk;
    private final Texts texts;

    public ClaimTrustCommand(ClaimDesk desk, Texts texts) {
        this.desk = desk;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-claim-trust")
                .description("Let a player use or build on a claim")
                .arg("claim", ArgType.STRING, "Claim name, or the id that /cc-claims shows")
                .arg("player", ArgType.STRING, "Player name or UUID")
                .arg("level", ArgType.STRING, "use or build");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(ClaimDesk.onlyPlayers());
        }
        Optional<Trust> level = Arrays.stream(Trust.values())
                .filter(trust -> trust.name().equalsIgnoreCase(context.string("level")))
                .findFirst();
        if (level.isEmpty()) {
            return Result.success(Reply.of(tr.t("controlcore.claims.level")));
        }
        return desk.named(who.get(), context.string("claim"), tr)
                .fold(
                        claim -> desk.reply(
                                desk.trust(who.get(), claim.id(), context.string("player"), level, tr), context, tr),
                        Result::failure);
    }
}
