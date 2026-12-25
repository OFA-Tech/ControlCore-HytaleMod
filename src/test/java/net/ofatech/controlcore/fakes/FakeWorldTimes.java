package net.ofatech.controlcore.fakes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.ports.game.WorldTimes;

/** Moves time forward only, as Hytale's {@code setDayTime} does; the numbers of the periods are the fake's own. */
public final class FakeWorldTimes implements WorldTimes {

    public final Map<String, Clock> clocks = new ConcurrentHashMap<>();
    /** One entry for each time a world was changed, as {@code world:time:paused}. */
    public final List<String> written = new ArrayList<>();

    public volatile boolean fails;

    public void world(String name, int minuteOfDay, int day, boolean paused) {
        clocks.put(name, new Clock(name, minuteOfDay, day, paused));
    }

    @Override
    public List<String> worlds() {
        return new ArrayList<>(clocks.keySet());
    }

    @Override
    public Optional<Clock> read(String world) {
        return Optional.ofNullable(clocks.get(world));
    }

    @Override
    public CompletableFuture<Optional<Changed>> setHour(String world, double hour) {
        return forward(world, (int) Math.round(hour * 60));
    }

    @Override
    public CompletableFuture<Optional<Changed>> setPeriod(String world, Period period) {
        int minutes = switch (period) {
            case DAWN -> 288;
            case MIDDAY -> 720;
            case DUSK -> 1152;
            case MIDNIGHT -> 0;
        };
        return forward(world, minutes);
    }

    private CompletableFuture<Optional<Changed>> forward(String world, int minutes) {
        Clock before = clocks.get(world);
        if (before == null || fails) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        long now = before.day() * 1440L + before.minuteOfDay();
        long target = before.day() * 1440L + minutes;
        if (target < now) {
            target += 1440;
        }
        Clock after = new Clock(world, (int) (target % 1440), (int) (target / 1440), before.paused());
        clocks.put(world, after);
        written.add(world + ":" + after.at() + ":" + after.paused());
        return CompletableFuture.completedFuture(Optional.of(new Changed(before, after)));
    }

    @Override
    public CompletableFuture<Optional<Changed>> setPaused(String world, boolean paused) {
        Clock before = clocks.get(world);
        if (before == null || fails) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        Clock after = new Clock(world, before.minuteOfDay(), before.day(), paused);
        clocks.put(world, after);
        written.add(world + ":" + after.at() + ":" + paused);
        return CompletableFuture.completedFuture(Optional.of(new Changed(before, after)));
    }
}
