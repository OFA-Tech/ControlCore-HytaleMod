package net.ofatech.controlcore.application.world;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.WarpsApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/** Warps with one player's rights: Hytale's permission for each call, asked again at every call. */
record ActingWarps(WarpsApi root, WarpService warps, Acting who) implements WarpsApi {

    @Override
    public WarpsApi actingFor(PlayerId player) {
        return root.actingFor(player);
    }

    @Override
    public boolean available() {
        return warps.available();
    }

    @Override
    public List<Warp> list() {
        return warps.list(Optional.of(who.who())).stream()
                .map(WarpsApiService::shown)
                .toList();
    }

    @Override
    public CompletableFuture<Result<String>> go(PlayerId player, String warp) {
        return who.run(() -> warps.go(Optional.of(who.who()), player, warp));
    }

    @Override
    public CompletableFuture<Result<String>> set(PlayerId player, String warp, boolean replace) {
        if (!who.own(player)) {
            return CompletableFuture.completedFuture(ActingPlayers.forbidden("Warps", ActingPlayers.OWN));
        }
        return who.run(() -> warps.set(Optional.of(who.who()), player, warp, replace));
    }

    @Override
    public CompletableFuture<Result<String>> remove(String warp) {
        return who.run(() -> warps.remove(Optional.of(who.who()), warp));
    }
}
