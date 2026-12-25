package net.ofatech.controlcore.application.world;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.TimeApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.WorldTimes;
import net.ofatech.controlcore.domain.result.Result;

/** The time API for a mod, with every right. */
@AutoService(TimeApi.class)
public final class TimeApiService implements TimeApi {

    private final TimeService times;
    private final ActingPlayers acting;

    public TimeApiService(TimeService times, ActingPlayers acting) {
        this.times = times;
        this.acting = acting;
    }

    @Override
    public TimeApi actingFor(PlayerId player) {
        return new ActingTime(this, times, acting.of(player));
    }

    @Override
    public List<Time> list() {
        return shown(times, Optional.empty());
    }

    @Override
    public CompletableFuture<Result<String>> set(String world, double hour) {
        return times.setHour(Optional.empty(), world, hour);
    }

    @Override
    public CompletableFuture<Result<String>> set(String world, Period period) {
        return times.setPeriod(Optional.empty(), world, period(period));
    }

    @Override
    public CompletableFuture<Result<String>> setPaused(String world, boolean paused) {
        return times.setPaused(Optional.empty(), world, paused);
    }

    static List<Time> shown(TimeService times, Optional<PlayerId> who) {
        return times.list(who).stream()
                .map(clock -> new Time(
                        clock.world(),
                        clock.minuteOfDay() / 60,
                        clock.minuteOfDay() % 60,
                        clock.day(),
                        clock.paused(),
                        times.keepers(clock.world())))
                .toList();
    }

    static WorldTimes.Period period(Period period) {
        return WorldTimes.Period.valueOf(period.name());
    }
}
