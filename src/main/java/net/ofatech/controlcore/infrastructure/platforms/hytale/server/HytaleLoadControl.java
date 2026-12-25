package net.ofatech.controlcore.infrastructure.platforms.hytale.server;

import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.HytaleServerConfig;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import java.util.Optional;
import net.ofatech.controlcore.domain.ports.game.LoadControl;

public final class HytaleLoadControl implements LoadControl {

    @Override
    public int viewDistance() {
        return HytaleServer.get().getConfig().getMaxViewRadius();
    }

    @Override
    public void setViewDistance(int chunks, boolean save) {
        HytaleServerConfig config = HytaleServer.get().getConfig();
        // The setter marks the config changed, and Hytale saves a changed config every minute.
        boolean waiting = !save && config.consumeHasChanged();
        config.setMaxViewRadius(chunks);
        if (!save) {
            config.consumeHasChanged();
            if (waiting) {
                config.markChanged();
            }
        }
        HytaleServerConfiguration.applyViewRadius(chunks);
    }

    @Override
    public boolean exists(String world) {
        return Universe.get().getWorld(world) != null || Universe.get().isWorldLoadable(world);
    }

    @Override
    public Optional<Boolean> spawning(String world) {
        return Optional.ofNullable(Universe.get().getWorld(world))
                .map(found -> found.getWorldConfig().isSpawningNPC());
    }

    @Override
    public void setSpawning(String world, boolean on) {
        World found = Universe.get().getWorld(world);
        if (found != null) {
            found.getWorldConfig().setSpawningNPC(on);
            // Or a world saved while it was off would keep it off.
            if (on) {
                found.getWorldConfig().markChanged();
            }
        }
    }
}
