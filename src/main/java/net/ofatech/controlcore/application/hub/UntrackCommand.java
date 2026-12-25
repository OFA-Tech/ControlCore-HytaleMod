package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class UntrackCommand implements ModCommand {

    private final TrackingService tracking;
    private final Texts texts;

    public UntrackCommand(TrackingService tracking, Texts texts) {
        this.tracking = tracking;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-untrack")
                .description("Stop tracking the goal shown on your screen")
                .requirePlayer();
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        PlayerId player = context.sender().player().orElseThrow().id();
        if (!tracking.stop(player)) {
            return Result.failure(Error.notFound(
                    "Hub.NothingTracked",
                    Text.key("controlcore.errors.hub.nothing_tracked", "You are not tracking anything.")));
        }
        return Result.success(Reply.of(texts.forSender(context.sender())
                .translate(Text.key("controlcore.hub.tracking.stopped", "Stopped tracking."))));
    }
}
