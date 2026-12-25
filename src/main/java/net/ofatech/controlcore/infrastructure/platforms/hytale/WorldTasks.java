package net.ofatech.controlcore.infrastructure.platforms.hytale;

import com.hypixel.hytale.server.core.universe.world.World;

/** A world that is closing takes no more tasks and throws, which must not end a loop over players or worlds. */
public final class WorldTasks {

    private WorldTasks() {}

    public static boolean run(World world, Runnable task) {
        try {
            world.execute(task);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
