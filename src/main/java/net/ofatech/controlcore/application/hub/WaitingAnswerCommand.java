package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class WaitingAnswerCommand implements ModCommand {

    private final WaitingService waiting;
    private final Texts texts;

    public WaitingAnswerCommand(WaitingService waiting, Texts texts) {
        this.waiting = waiting;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-waiting-answer")
                .description("Answer something that waits for you")
                .arg("item", ArgType.STRING, "The item's id (see /cc-waiting)")
                .arg("answer", ArgType.STRING, "One of its answers")
                .requirePlayer();
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        return waiting.answer(
                        context.sender().player().orElseThrow().id(), context.string("item"), context.string("answer"))
                .map(nothing -> Reply.of(texts.forSender(context.sender()).t("controlcore.hub.waiting.answered")));
    }
}
