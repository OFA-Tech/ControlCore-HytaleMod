package net.ofatech.controlcore.application.world;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.SpawnApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.result.Result;

/** The spawn API for a mod, with every right. */
@AutoService(SpawnApi.class)
public final class SpawnApiService implements SpawnApi {

    private final SpawnService spawns;
    private final ActingPlayers acting;

    public SpawnApiService(SpawnService spawns, ActingPlayers acting) {
        this.spawns = spawns;
        this.acting = acting;
    }

    @Override
    public SpawnApi actingFor(PlayerId player) {
        return new ActingSpawn(this, spawns, acting.of(player));
    }

    @Override
    public boolean available() {
        return spawns.available();
    }

    @Override
    public List<Spawn> list() {
        return spawns.list(Optional.empty()).stream()
                .map(SpawnApiService::shown)
                .toList();
    }

    @Override
    public CompletableFuture<Result<String>> go(PlayerId player, String world) {
        return spawns.go(Optional.empty(), player, world);
    }

    @Override
    public CompletableFuture<Result<String>> set(PlayerId player) {
        return spawns.set(Optional.empty(), player);
    }

    @Override
    public CompletableFuture<Result<String>> reset(String world) {
        return spawns.reset(Optional.empty(), world);
    }

    static Spawn shown(Spawns.Spawn spawn) {
        return new Spawn(spawn.world(), spawn.points(), spawn.x(), spawn.y(), spawn.z());
    }
}
