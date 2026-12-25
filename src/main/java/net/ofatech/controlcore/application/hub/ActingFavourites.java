package net.ofatech.controlcore.application.hub;

import java.util.List;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.HubFavouritesApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/** Favourites with one player's rights: their own and nobody else's. */
record ActingFavourites(FavouriteService favourites, Acting who) implements HubFavouritesApi {

    @Override
    public HubFavouritesApi actingFor(PlayerId player) {
        return favourites.actingFor(player);
    }

    @Override
    public List<String> of(PlayerId player) {
        return who.own(player) ? favourites.of(player) : List.of();
    }

    @Override
    public Result<Void> add(PlayerId player, String settingId) {
        return own(player, () -> favourites.add(player, settingId));
    }

    @Override
    public Result<Void> remove(PlayerId player, String settingId) {
        return own(player, () -> favourites.remove(player, settingId));
    }

    @Override
    public Result<Void> move(PlayerId player, String settingId, int index) {
        return own(player, () -> favourites.move(player, settingId, index));
    }

    private Result<Void> own(PlayerId player, Supplier<Result<Void>> change) {
        return who.own(player) ? who.run(change) : ActingPlayers.forbidden("Hub", ActingPlayers.OWN);
    }
}
