package net.ofatech.controlcore.application.world;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.WeatherApi;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/** The weather with one player's rights: Hytale's permission for each call, asked again at every call. */
record ActingWeather(WeatherApi root, WeatherService weather, Acting who) implements WeatherApi {

    @Override
    public WeatherApi actingFor(PlayerId player) {
        return root.actingFor(player);
    }

    @Override
    public boolean available() {
        return weather.available();
    }

    @Override
    public List<Sky> list() {
        return WeatherApiService.shown(weather, Optional.of(who.who()));
    }

    @Override
    public List<String> types() {
        return weather.types(Optional.of(who.who()));
    }

    @Override
    public CompletableFuture<Result<String>> set(String world, String type) {
        return who.run(() -> weather.set(Optional.of(who.who()), world, type));
    }

    @Override
    public CompletableFuture<Result<String>> clear(String world) {
        return who.run(() -> weather.clear(Optional.of(who.who()), world));
    }
}
