package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.builtin.weather.WeatherPlugin;
import com.hypixel.hytale.builtin.weather.resources.WeatherResource;
import com.hypixel.hytale.server.core.asset.type.weather.config.Weather;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.ports.game.WorldWeathers;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldTasks;

/**
 * The forced weather of Hytale's worlds, as {@code /weather set} and {@code /weather reset} do it: the weather
 * resource's forced weather and the world config's forced weather with {@code markChanged}, so Hytale saves it.
 */
public final class HytaleWorldWeathers implements WorldWeathers {

    private static final long WORLD_ANSWER_SECONDS = 10;

    private final Log log;

    public HytaleWorldWeathers(Log log) {
        this.log = log;
    }

    /** The builtin Weather plugin owns the resource; without it the resource type cannot even be asked for. */
    @Override
    public boolean available() {
        return WeatherPlugin.get() != null;
    }

    @Override
    public List<String> worlds() {
        return new ArrayList<>(Universe.get().getWorlds().keySet());
    }

    @Override
    public Optional<Sky> read(String name) {
        World world = Universe.get().getWorld(name);
        return world == null || !available() ? Optional.empty() : Optional.ofNullable(describe(world));
    }

    /** The live weather is an int read without a lock: possibly a moment old, never half written. */
    private static Sky describe(World world) {
        WeatherResource resource = world.getEntityStore().getStore().getResource(WeatherResource.getResourceType());
        if (resource == null) {
            return null;
        }
        int index = resource.getForcedWeatherIndex();
        Weather live =
                index == Weather.UNKNOWN_ID ? null : Weather.getAssetMap().getAsset(index);
        String saved = world.getWorldConfig().getForcedWeather();
        return new Sky(world.getName(), live == null ? "" : live.getId(), saved == null ? "" : saved);
    }

    @Override
    public List<String> types() {
        return Weather.getAssetMap().getAssetMap().keySet().stream()
                .filter(id -> !id.equalsIgnoreCase(Weather.UNKNOWN.getId()))
                .sorted(String::compareToIgnoreCase)
                .toList();
    }

    @Override
    public CompletableFuture<Optional<Changed>> set(String world, String weather) {
        return onWorld(world, "set the weather of", target -> force(target, weather));
    }

    @Override
    public CompletableFuture<Optional<Changed>> clear(String world) {
        return onWorld(world, "reset the weather of", target -> force(target, null));
    }

    private static void force(World world, String weather) {
        WeatherResource resource = world.getEntityStore().getStore().getResource(WeatherResource.getResourceType());
        resource.setForcedWeather(weather);
        world.getWorldConfig().setForcedWeather(weather);
        world.getWorldConfig().markChanged();
    }

    /**
     * On the world's thread, compares both parts and then writes both: the resource's forced weather and the config's
     * saved one, then {@code markChanged}, as {@code /weather set} does but with each part as it was.
     */
    @Override
    public CompletableFuture<Restored> restore(String name, Sky expectedNow, Sky old) {
        CompletableFuture<Restored> done = new CompletableFuture<>();
        World world = Universe.get().getWorld(name);
        if (world == null) {
            done.complete(Restored.WORLD_GONE);
            return done;
        }
        if (!available()) {
            done.complete(Restored.FAILED);
            return done;
        }
        done.completeOnTimeout(Restored.FAILED, WORLD_ANSWER_SECONDS, TimeUnit.SECONDS);
        Runnable task = () -> {
            try {
                if (done.isDone()) {
                    return;
                }
                Sky now = describe(world);
                if (now == null) {
                    done.complete(Restored.FAILED);
                } else if (!now.forced().equals(expectedNow.forced())
                        || !now.saved().equals(expectedNow.saved())) {
                    done.complete(Restored.CHANGED);
                } else {
                    WeatherResource resource =
                            world.getEntityStore().getStore().getResource(WeatherResource.getResourceType());
                    resource.setForcedWeather(old.forced().isEmpty() ? null : old.forced());
                    world.getWorldConfig().setForcedWeather(old.saved().isEmpty() ? null : old.saved());
                    world.getWorldConfig().markChanged();
                    done.complete(Restored.DONE);
                }
            } catch (Throwable e) {
                log.error("Could not put the weather of " + name + " back", e);
                Failures.throwIfFatal(e);
                done.complete(Restored.FAILED);
            }
        };
        if (world.isInThread()) {
            task.run();
        } else if (!WorldTasks.run(world, task, () -> done.completeAsync(() -> Restored.FAILED), log)) {
            done.complete(Restored.FAILED);
        }
        return done;
    }

    /** Reads before and after on the world's own thread, around the change. */
    private CompletableFuture<Optional<Changed>> onWorld(String name, String doing, Consumer<World> change) {
        CompletableFuture<Optional<Changed>> done = new CompletableFuture<>();
        World world = Universe.get().getWorld(name);
        if (world == null || !available()) {
            done.complete(Optional.empty());
            return done;
        }
        done.completeOnTimeout(Optional.empty(), WORLD_ANSWER_SECONDS, TimeUnit.SECONDS);
        Runnable task = () -> {
            try {
                if (done.isDone()) {
                    return;
                }
                Sky before = describe(world);
                change.accept(world);
                Sky after = describe(world);
                done.complete(
                        before == null || after == null ? Optional.empty() : Optional.of(new Changed(before, after)));
            } catch (Throwable e) {
                log.error("Could not " + doing + " " + name, e);
                Failures.throwIfFatal(e);
                done.complete(Optional.empty());
            }
        };
        if (world.isInThread()) {
            task.run();
        } else if (!WorldTasks.run(world, task, () -> done.completeAsync(Optional::empty), log)) {
            done.complete(Optional.empty());
        }
        return done;
    }
}
