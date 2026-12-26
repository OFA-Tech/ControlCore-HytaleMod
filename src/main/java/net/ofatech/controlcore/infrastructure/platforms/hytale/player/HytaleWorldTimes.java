package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.server.core.modules.time.WorldTimeResource;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.WorldConfig;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.ports.game.WorldTimes;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldAnswer;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldTasks;

/**
 * The game time of Hytale's worlds, as {@code /time} sets it: {@code WorldTimeResource.setDayTime} and the world config's
 * pause with {@code markChanged}. Hytale copies a changed time into the config only when the world stops, so the time
 * is saved at shutdown, not by the periodic save.
 */
public final class HytaleWorldTimes implements WorldTimes {

    private static final long WORLD_ANSWER_SECONDS = 10;
    /** Hytale's day is 24 hours of which 60 percent is daylight; {@code /time Dawn} and the others work out from this. */
    private static final double DAYLIGHT_HOURS = 24 * WorldTimeResource.DAYTIME_PORTION_PERCENTAGE;

    private final Log log;

    public HytaleWorldTimes(Log log) {
        this.log = log;
    }

    @Override
    public List<String> worlds() {
        return new ArrayList<>(Universe.get().getWorlds().keySet());
    }

    @Override
    public Optional<Clock> read(String name) {
        World world = Universe.get().getWorld(name);
        return world == null ? Optional.empty() : Optional.ofNullable(describe(world));
    }

    /** From the volatile game time alone, so a read from any thread cannot see half a change. */
    private static Clock describe(World world) {
        WorldTimeResource resource = world.getEntityStore().getStore().getResource(WorldTimeResource.getResourceType());
        Instant now = resource == null ? null : resource.getGameTime();
        if (now == null) {
            return null;
        }
        LocalDateTime at = LocalDateTime.ofInstant(now, WorldTimeResource.ZONE_OFFSET);
        return new Clock(
                world.getName(),
                at.getHour() * 60 + at.getMinute(),
                at.getDayOfYear(),
                world.getWorldConfig().isGameTimePaused());
    }

    @Override
    public CompletableFuture<Optional<Changed>> setHour(String world, double hour) {
        return onWorld(world, "set the hour of", target -> setDay(target, hour));
    }

    @Override
    public CompletableFuture<Optional<Changed>> setPeriod(String world, Period period) {
        double hour = switch (period) {
            case DAWN -> (24 - DAYLIGHT_HOURS) / 2;
            case MIDDAY -> 12;
            case DUSK -> (24 - DAYLIGHT_HOURS) / 2 + DAYLIGHT_HOURS;
            case MIDNIGHT -> 0;
        };
        return onWorld(world, "set the time of", target -> setDay(target, hour));
    }

    @Override
    public CompletableFuture<Optional<Changed>> setPaused(String world, boolean paused) {
        return onWorld(world, "pause the time of", target -> {
            WorldConfig config = target.getWorldConfig();
            if (config.isGameTimePaused() != paused) {
                // What /time pause does, and markChanged as well, which is what makes Hytale write the config.
                config.setGameTimePaused(paused);
                config.markChanged();
            }
        });
    }

    private static void setDay(World world, double hour) {
        WorldTimeResource resource = world.getEntityStore().getStore().getResource(WorldTimeResource.getResourceType());
        resource.setDayTime(hour / 24, world, world.getEntityStore().getStore());
    }

    /** Reads before and after on the world's own thread, around the change. */
    private CompletableFuture<Optional<Changed>> onWorld(String name, String doing, Consumer<World> change) {
        World world = Universe.get().getWorld(name);
        if (world == null) {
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
                Clock before = describe(world);
                change.accept(world);
                Clock after = describe(world);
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
