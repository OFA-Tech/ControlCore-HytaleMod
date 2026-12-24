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
public final class FavouriteRemoveCommand implements ModCommand {

    private final FavouriteService favourites;
    private final Texts texts;

    public FavouriteRemoveCommand(FavouriteService favourites, Texts texts) {
        this.favourites = favourites;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-favourite-remove")
                .description("Take a setting off Home")
                .arg("setting", ArgType.STRING, "The setting's id (see /cc-favourites)")
                .requirePlayer();
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        String id = context.string("setting");
        return favourites
                .remove(context.sender().player().orElseThrow().id(), id)
                .map(nothing ->
                        Reply.of(texts.forSender(context.sender()).t("controlcore.hub.favourites.removed", "id", id)));
    }
}
