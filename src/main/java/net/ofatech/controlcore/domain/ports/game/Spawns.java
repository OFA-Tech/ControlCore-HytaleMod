package net.ofatech.controlcore.domain.ports.game;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;

/** The spawn of each world as Hytale keeps it in the world's config. Nothing is kept here. */
public interface Spawns {

    /**
     * A world's spawn.
     *
     * @param points how many spawn points its provider has; the position is the first one, NaN where Hytale has not
     *     worked it out yet
     */
    record Spawn(String world, int points, double x, double y, double z) {

        /** Where it is, as History and the screen show it. */
        public String where() {
            String at = shown(x) + ", " + shown(y) + ", " + shown(z);
            return points > 1 ? at + " (" + points + " points)" : at;
        }

        private static String shown(double value) {
            return Double.isNaN(value) ? "?" : Long.toString(Math.round(value));
        }
    }

    /**
     * What a change did.
     *
     * @param after the spawn now; the world's default after a reset, which Hytale may not have worked out yet
     */
    record Changed(Spawn before, Spawn after) {}

    /** False when Hytale's Teleport plugin, which owns {@code /spawn}, is off. */
    boolean available();

    /** The names of the loaded worlds. */
    List<String> worlds();

    /** @return empty if there is no such world */
    Optional<Spawn> read(String world);

    /**
     * Moves the player to the spawn of {@code world}, as Hytale's {@code /spawn} does, on the player's world thread,
     * and keeps the place the player left for {@code /back}.
     *
     * @return false if the player is gone, the world is gone or the spawn cannot be worked out
     */
    CompletableFuture<Boolean> go(PlayerId player, String world);

    /**
     * Makes the place where the player stands, with the player's facing, the spawn of the player's world, on that
     * world's thread, and tells Hytale the config changed. Whatever provider the world had is replaced.
     *
     * @return empty if the player is gone
     */
    CompletableFuture<Optional<Changed>> setAt(PlayerId player);

    /**
     * Clears the world's own spawn so its default is used, on that world's thread, and tells Hytale the config
     * changed, which Hytale's own command does not.
     *
     * @return empty if there is no such world
     */
    CompletableFuture<Optional<Changed>> reset(String world);
}
