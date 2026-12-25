package net.ofatech.controlcore.application.world;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.WarpsApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.Warps;
import net.ofatech.controlcore.domain.result.Result;

/** The warps API for a mod, with every right. */
@AutoService(WarpsApi.class)
public final class WarpsApiService implements WarpsApi {

    private final WarpService warps;
    private final ActingPlayers acting;

    public WarpsApiService(WarpService warps, ActingPlayers acting) {
        this.warps = warps;
        this.acting = acting;
    }

    @Override
    public WarpsApi actingFor(PlayerId player) {
        return new ActingWarps(this, warps, acting.of(player));
    }

    @Override
    public boolean available() {
        return warps.available();
    }

    @Override
    public List<Warp> list() {
        return warps.list(Optional.empty()).stream().map(WarpsApiService::shown).toList();
    }

    @Override
    public CompletableFuture<Result<String>> go(PlayerId player, String warp) {
        return warps.go(Optional.empty(), player, warp);
    }

    @Override
    public CompletableFuture<Result<String>> set(PlayerId player, String warp, boolean replace) {
        return warps.set(Optional.empty(), player, warp, replace);
    }

    @Override
    public CompletableFuture<Result<String>> remove(String warp) {
        return warps.remove(Optional.empty(), warp);
    }

    static Warp shown(Warps.Warp warp) {
        return new Warp(warp.id(), warp.world(), warp.x(), warp.y(), warp.z(), warp.creator());
    }
}
