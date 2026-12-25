package net.ofatech.controlcore.application.world;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.SpawnApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/** The spawn with one player's rights: Hytale's permission for each call, asked again at every call. */
record ActingSpawn(SpawnApi root, SpawnService spawns, Acting who) implements SpawnApi {

    @Override
    public SpawnApi actingFor(PlayerId player) {
        return root.actingFor(player);
    }

    @Override
    public boolean available() {
        return spawns.available();
    }

    @Override
    public List<Spawn> list() {
        return spawns.list(Optional.of(who.who())).stream()
                .map(SpawnApiService::shown)
                .toList();
    }

    @Override
    public CompletableFuture<Result<String>> go(PlayerId player, String world) {
        return who.run(() -> spawns.go(Optional.of(who.who()), player, world));
    }

    @Override
    public CompletableFuture<Result<String>> set(PlayerId player) {
        if (!who.own(player)) {
            return CompletableFuture.completedFuture(ActingPlayers.forbidden("Spawn", ActingPlayers.OWN));
        }
        return who.run(() -> spawns.set(Optional.of(who.who()), player));
    }

    @Override
    public CompletableFuture<Result<String>> reset(String world) {
        return who.run(() -> spawns.reset(Optional.of(who.who()), world));
    }
}
