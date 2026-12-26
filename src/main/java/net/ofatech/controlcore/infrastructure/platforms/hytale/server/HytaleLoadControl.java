package net.ofatech.controlcore.infrastructure.platforms.hytale.server;

import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.HytaleServerConfig;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.WorldConfig;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.ports.game.LoadControl;

public final class HytaleLoadControl implements LoadControl {

    /** The creature spawning of one world, as its config holds it. */
    interface Spawn {

        boolean on();

        void set(boolean on);

        void markChanged();
    }

    private final Supplier<HytaleServerConfig> server;
    private final IntConsumer applyViewRadius;
    private final Function<String, Optional<Spawn>> worlds;

    public HytaleLoadControl() {
        this(
                () -> HytaleServer.get().getConfig(),
                HytaleServerConfiguration::applyViewRadius,
                HytaleLoadControl::spawnOf);
    }

    HytaleLoadControl(
            Supplier<HytaleServerConfig> server,
            IntConsumer applyViewRadius,
            Function<String, Optional<Spawn>> worlds) {
        this.server = server;
        this.applyViewRadius = applyViewRadius;
        this.worlds = worlds;
    }

    private static Optional<Spawn> spawnOf(String world) {
        return Optional.ofNullable(Universe.get().getWorld(world)).map(found -> {
            WorldConfig config = found.getWorldConfig();
            return new Spawn() {
                @Override
                public boolean on() {
                    return config.isSpawningNPC();
                }

                @Override
                public void set(boolean on) {
                    config.setSpawningNPC(on);
                }

                @Override
                public void markChanged() {
                    config.markChanged();
                }
            };
        });
    }

    @Override
    public int viewDistance() {
        return server.get().getMaxViewRadius();
    }

    @Override
    public void setViewDistance(int chunks, boolean save) {
        HytaleServerConfig config = server.get();
        // The setter marks the config changed, and Hytale saves a changed config every minute.
        boolean waiting = !save && config.consumeHasChanged();
        config.setMaxViewRadius(chunks);
        if (!save) {
            config.consumeHasChanged();
            if (waiting) {
                config.markChanged();
            }
        }
        applyViewRadius.accept(chunks);
    }

    @Override
    public boolean exists(String world) {
        return Universe.get().getWorld(world) != null || Universe.get().isWorldLoadable(world);
    }

    @Override
    public Optional<Boolean> spawning(String world) {
        return worlds.apply(world).map(Spawn::on);
    }

    @Override
    public void setSpawning(String world, boolean on) {
        worlds.apply(world).ifPresent(found -> {
            found.set(on);
            // Or a world saved while it was off would keep it off.
            if (on) {
                found.markChanged();
            }
        });
    }
}
