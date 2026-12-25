package net.ofatech.controlcore.domain.ports.game;

import java.util.Optional;

/** The two things that cost a slow server the most: how far it sends, and whether it spawns creatures. */
public interface LoadControl {

    int viewDistance();

    /** Applies it to the players online without saving it to the server config. */
    void setViewDistance(int chunks, boolean save);

    /** False once the world is neither loaded nor on disk. */
    boolean exists(String world);

    /** Empty while the world is not loaded. */
    Optional<Boolean> spawning(String world);

    void setSpawning(String world, boolean on);
}
