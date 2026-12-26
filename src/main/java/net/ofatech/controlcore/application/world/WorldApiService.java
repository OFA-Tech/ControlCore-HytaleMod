package net.ofatech.controlcore.application.world;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.api.SpawnApi;
import net.ofatech.controlcore.api.TimeApi;
import net.ofatech.controlcore.api.WarpsApi;
import net.ofatech.controlcore.api.WeatherApi;
import net.ofatech.controlcore.api.WorldApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;

@AutoService(WorldApi.class)
public final class WorldApiService implements WorldApi {

    private final WarpsApi warps;
    private final SpawnApi spawn;
    private final TimeApi time;
    private final WeatherApi weather;
    private final TimeKeepers keepers;
    private final ActingPlayers acting;

    public WorldApiService(
            WarpsApi warps,
            SpawnApi spawn,
            TimeApi time,
            WeatherApi weather,
            TimeKeepers keepers,
            ActingPlayers acting) {
        this.warps = warps;
        this.spawn = spawn;
        this.time = time;
        this.weather = weather;
        this.keepers = keepers;
        this.acting = acting;
    }

    @Override
    public WorldApi actingFor(PlayerId player) {
        return new ActingWorld(
                this,
                warps.actingFor(player),
                spawn.actingFor(player),
                time.actingFor(player),
                weather.actingFor(player),
                acting.of(player));
    }

    @Override
    public WarpsApi warps() {
        return warps;
    }

    @Override
    public SpawnApi spawn() {
        return spawn;
    }

    @Override
    public TimeApi time() {
        return time;
    }

    @Override
    public WeatherApi weather() {
        return weather;
    }

    @Override
    public Subscription keepsTime(String modId, String world) {
        return keepers.keep(modId, world);
    }
}
