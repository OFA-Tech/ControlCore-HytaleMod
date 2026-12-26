package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.List;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.hub.Upcoming;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class UpcomingCommand implements ModCommand {

    private final UpcomingService upcoming;
    private final Texts texts;

    public UpcomingCommand(UpcomingService upcoming, Texts texts) {
        this.upcoming = upcoming;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-upcoming").description("List what is coming up, soonest first");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        List<Upcoming> entries = context.sender()
                .player()
                .map(player -> upcoming.of(player.id()))
                .orElseGet(upcoming::ofEveryone);
        if (entries.isEmpty()) {
            return Result.success(Reply.of(tr.t("controlcore.hub.upcoming.none")));
        }
        return Result.success(Reply.of(String.join(
                "\n",
                entries.stream().map(entry -> "- " + upcoming.line(entry, tr)).toList())));
    }
}
