package net.ofatech.controlcore.application.slowdown;

import com.google.auto.service.AutoService;
import java.util.Optional;
import java.util.stream.Collectors;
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
public final class SlowdownCommand implements ModCommand {

    private final SlowdownService slowdown;
    private final Texts texts;

    public SlowdownCommand(SlowdownService slowdown, Texts texts) {
        this.slowdown = slowdown;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-slowdown").description("What slowdown protection has lowered; admins only");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        return slowdown.status(who)
                .map(status -> Reply.of(slowdown.section(tr).lines().stream()
                        .map(line -> line.label() + ": " + line.value())
                        .collect(Collectors.joining("\n"))));
    }
}
