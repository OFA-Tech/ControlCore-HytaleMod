package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class FavouritesCommand implements ModCommand {

    private final FavouriteService favourites;
    private final Texts texts;

    public FavouritesCommand(FavouriteService favourites, Texts texts) {
        this.favourites = favourites;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-favourites")
                .description("List the settings you keep on Home")
                .requirePlayer();
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        List<String> ids = favourites.of(context.sender().player().orElseThrow().id());
        return Result.success(Reply.of(
                ids.isEmpty()
                        ? texts.forSender(context.sender()).t("controlcore.hub.favourites.none")
                        : ids.stream().map(id -> "- " + id).collect(Collectors.joining("\n"))));
    }
}
