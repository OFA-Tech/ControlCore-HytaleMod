package net.ofatech.controlcore.api;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The spawn of Hytale's worlds ({@code /spawn}, {@code /spawn <player>}, {@code /spawn set}, {@code /spawn set
 * default}). The spawn is kept by Hytale in the world's config; ControlCore keeps nothing. Changes are recorded in
 * History (kind {@code SPAWN}) with who made them, before and after, and can be rolled back from History. Changes that Hytale's
 * commands or other mods make are not recorded.
 *
 * <p>With {@link #actingFor}, a player needs the permission of the matching Hytale command: {@code spawn} to go,
 * {@code spawn <player>} to send somebody else, {@code spawn set} and {@code spawn set default}; one that cannot be
 * found or resolved refuses. Going yourself needs nothing else, not even the Teleport right. Moving another player also
 * needs the Teleport right of the Players page, and a player may not move an admin. Changes may be called from any
 * thread.
 *
 * @since API 2.14.0
 */
public interface SpawnApi {

    /**
     * The spawn of one world.
     *
     * @param points how many spawn points the world's provider has; the position is the first one, NaN where Hytale has
     *     not worked it out yet
     */
    record Spawn(String world, int points, double x, double y, double z) {}

    /** The same, limited to what {@code player} may do as themselves. */
    SpawnApi actingFor(PlayerId player);

    /** False when Hytale's Teleport plugin, which owns {@code /spawn}, is off; every call then answers so. */
    boolean available();

    /**
     * The spawn of each loaded world. With {@link #actingFor} it is empty for a player who may use none of Hytale's
     * spawn commands.
     */
    List<Spawn> list();

    /**
     * Moves a player to the spawn of a world.
     *
     * @param world the world's name; blank for the world the player is in, as {@code /spawn} does
     * @return the name of the world, or why not
     */
    CompletableFuture<Result<String>> go(PlayerId player, String world);

    /**
     * Makes the place where the player stands, with the player's facing, the spawn of the player's world. This
     * replaces whatever provider the world had, including one with several points. With {@link #actingFor} only for the
     * player acting.
     *
     * @return the name of the world, or why not
     */
    CompletableFuture<Result<String>> set(PlayerId player);

    /**
     * Clears the world's own spawn so its default is used, and tells Hytale that the config changed, which Hytale's
     * own {@code /spawn set default} does not.
     *
     * @return the name of the world, or why not
     */
    CompletableFuture<Result<String>> reset(String world);
}
