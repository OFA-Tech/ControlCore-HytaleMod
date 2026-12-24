package net.ofatech.controlcore.infrastructure.platforms.hytale.server;

import com.hypixel.hytale.server.core.HytaleServer;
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
    public void setViewDistance(int chunks) {
        HytaleServer.get().getConfig().setMaxViewRadius(chunks);
        HytaleServerConfiguration.applyViewRadius(chunks);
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
        }
    }
}
