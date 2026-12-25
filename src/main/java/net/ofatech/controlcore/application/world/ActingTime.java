package net.ofatech.controlcore.application.world;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.TimeApi;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/** The time with one player's rights: Hytale's permission for each call, asked again at every call. */
record ActingTime(TimeApi root, TimeService times, Acting who) implements TimeApi {

    @Override
    public TimeApi actingFor(PlayerId player) {
        return root.actingFor(player);
    }

    @Override
    public List<Time> list() {
        return TimeApiService.shown(times, Optional.of(who.who()));
    }

    @Override
    public CompletableFuture<Result<String>> set(String world, double hour) {
        return who.run(() -> times.setHour(Optional.of(who.who()), world, hour));
    }

    @Override
    public CompletableFuture<Result<String>> set(String world, Period period) {
        return who.run(() -> times.setPeriod(Optional.of(who.who()), world, TimeApiService.period(period)));
    }

    @Override
    public CompletableFuture<Result<String>> setPaused(String world, boolean paused) {
        return who.run(() -> times.setPaused(Optional.of(who.who()), world, paused));
    }
}
