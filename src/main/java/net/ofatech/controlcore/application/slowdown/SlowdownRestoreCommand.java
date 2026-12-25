package net.ofatech.controlcore.application.slowdown;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class SlowdownRestoreCommand implements ModCommand {

    private final SlowdownService slowdown;
    private final Texts texts;

    public SlowdownRestoreCommand(SlowdownService slowdown, Texts texts) {
        this.slowdown = slowdown;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-slowdown-restore")
                .description("Put back what slowdown protection lowered; admins only");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        return slowdown.restoreNow(who).map(done -> Reply.of(tr.t("controlcore.slowdown.restored")));
    }
}
