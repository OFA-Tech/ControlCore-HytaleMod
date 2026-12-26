package net.ofatech.controlcore.application.world;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.WeatherApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.WorldWeathers;
import net.ofatech.controlcore.domain.result.Result;

/** The weather API for a mod, with every right. */
@AutoService(WeatherApi.class)
public final class WeatherApiService implements WeatherApi {

    private final WeatherService weather;
    private final ActingPlayers acting;

    public WeatherApiService(WeatherService weather, ActingPlayers acting) {
        this.weather = weather;
        this.acting = acting;
    }

    @Override
    public WeatherApi actingFor(PlayerId player) {
        return new ActingWeather(this, weather, acting.of(player));
    }

    @Override
    public boolean available() {
        return weather.available();
    }

    @Override
    public List<Sky> list() {
        return shown(weather, Optional.empty());
    }

    @Override
    public List<String> types() {
        return weather.types(Optional.empty());
    }

    @Override
    public CompletableFuture<Result<String>> set(String world, String weather) {
        return this.weather.set(Optional.empty(), world, weather);
    }

    @Override
    public CompletableFuture<Result<String>> clear(String world) {
        return weather.clear(Optional.empty(), world);
    }

    static List<Sky> shown(WeatherService weather, Optional<PlayerId> who) {
        return weather.list(who).stream().map(WeatherApiService::sky).toList();
    }

    private static Sky sky(WorldWeathers.Sky sky) {
        return new Sky(sky.world(), none(sky.forced()), none(sky.saved()));
    }

    private static Optional<String> none(String id) {
        return id.isEmpty() ? Optional.empty() : Optional.of(id);
    }
}
