package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class WaitingCommand implements ModCommand {

    private final WaitingService waiting;
    private final Texts texts;

    public WaitingCommand(WaitingService waiting, Texts texts) {
        this.waiting = waiting;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-waiting")
                .description("List what waits for your answer")
                .requirePlayer();
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        List<WaitingItem> items =
                waiting.of(context.sender().player().orElseThrow().id());
        if (items.isEmpty()) {
            return Result.success(Reply.of(tr.t("controlcore.hub.waiting.none")));
        }
        List<String> lines = new ArrayList<>();
        for (WaitingItem item : items) {
            lines.add("- " + item.id() + ": " + tr.translate(item.title()) + " " + tr.translate(item.body()));
            item.from().ifPresent(player -> lines.add("    " + tr.translate(WaitingService.sentBy(player))));
            waiting.timeLeft(item).ifPresent(left -> lines.add("    " + tr.translate(left)));
            item.answers()
                    .forEach((answer, label) -> lines.add(
                            "    /cc-waiting-answer " + item.id() + " " + answer + " = " + tr.translate(label)));
        }
        return Result.success(Reply.of(String.join("\n", lines)));
    }
}
