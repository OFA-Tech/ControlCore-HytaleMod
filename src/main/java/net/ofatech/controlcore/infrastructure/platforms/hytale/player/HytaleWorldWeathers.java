package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.builtin.weather.WeatherPlugin;
import com.hypixel.hytale.builtin.weather.resources.WeatherResource;
import com.hypixel.hytale.server.core.asset.type.weather.config.Weather;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.ports.game.WorldWeathers;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldAnswer;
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
        World world = Universe.get().getWorld(name);
        if (world == null) {
            return CompletableFuture.completedFuture(Restored.WORLD_GONE);
        }
        if (!available()) {
            return CompletableFuture.completedFuture(Restored.FAILED);
        }
        WorldAnswer<Restored> answer =
                WorldAnswer.giveUpAfter(Duration.ofSeconds(WORLD_ANSWER_SECONDS), Restored.FAILED);
        Runnable task = () -> {
            if (!answer.start()) {
                return;
            }
            try {
                Sky now = describe(world);
                if (now == null) {
                    answer.finish(Restored.FAILED);
                } else if (!now.forced().equals(expectedNow.forced())
                        || !now.saved().equals(expectedNow.saved())) {
                    answer.finish(Restored.CHANGED);
                } else {
                    WeatherResource resource =
                            world.getEntityStore().getStore().getResource(WeatherResource.getResourceType());
                    resource.setForcedWeather(old.forced().isEmpty() ? null : old.forced());
                    world.getWorldConfig().setForcedWeather(old.saved().isEmpty() ? null : old.saved());
                    world.getWorldConfig().markChanged();
                    answer.finish(Restored.DONE);
                }
            } catch (Throwable e) {
                log.error("Could not put the weather of " + name + " back", e);
                Failures.throwIfFatal(e);
                answer.finish(Restored.FAILED);
            }
        };
        if (world.isInThread()) {
            task.run();
        } else if (!WorldTasks.run(world, task, () -> answer.dropped(Restored.FAILED), log)) {
            answer.giveUp(Restored.FAILED);
        }
        return answer.future();
    }

    /** Reads before and after on the world's own thread, around the change. */
    private CompletableFuture<Optional<Changed>> onWorld(String name, String doing, Consumer<World> change) {
        World world = Universe.get().getWorld(name);
        if (world == null || !available()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        // The change is on the world's thread: one that started is waited for and told as it happened.
        WorldAnswer<Optional<Changed>> answer =
                WorldAnswer.giveUpAfter(Duration.ofSeconds(WORLD_ANSWER_SECONDS), Optional.empty());
        Runnable task = () -> {
            if (!answer.start()) {
                return;
            }
            try {
                Sky before = describe(world);
                change.accept(world);
                Sky after = describe(world);
                answer.finish(
                        before == null || after == null ? Optional.empty() : Optional.of(new Changed(before, after)));
            } catch (Throwable e) {
                log.error("Could not " + doing + " " + name, e);
                Failures.throwIfFatal(e);
                answer.finish(Optional.empty());
            }
        };
        if (world.isInThread()) {
            task.run();
        } else if (!WorldTasks.run(world, task, () -> answer.dropped(Optional.empty()), log)) {
            answer.giveUp(Optional.empty());
        }
        return answer.future();
    }
}
