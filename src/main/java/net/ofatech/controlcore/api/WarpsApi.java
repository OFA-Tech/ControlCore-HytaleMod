package net.ofatech.controlcore.api;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Hytale's warps ({@code /warp go}, {@code list}, {@code set}, {@code remove}). Hytale's own plain calls skip the
 * events other mods use to protect a warp; these fire them first and honour a cancel. Changes are recorded in History
 * (kind {@code WARP}) with who made them, and can be rolled back from History. Changes that Hytale's commands or other mods make
 * are not recorded.
 *
 * <p>With {@link #actingFor}, a player needs the permission of the matching Hytale command ({@code warp.list},
 * {@code warp.go}, {@code warp.set}, {@code warp.remove}); one that cannot be found or resolved refuses. Going
 * yourself needs only that permission. Moving another player also passes the Teleport checks of the Players page: the
 * Teleport right, and a protected admin is refused. Changes may be called from any thread.
 *
 * @since API 2.14.0
 */
public interface WarpsApi {

    /**
     * A warp.
     *
     * @param id the name as it was set
     * @param creator the name of the player who set it
     */
    record Warp(String id, String world, double x, double y, double z, String creator) {}

    /** The same, limited to what {@code player} may do as themselves. */
    WarpsApi actingFor(PlayerId player);

    /** False when Hytale's Teleport plugin is off or has not loaded the warps; every call then answers so. */
    boolean available();

    /** The warps, by name. With {@link #actingFor} it is empty for a player without the right to list them. */
    List<Warp> list();

    /**
     * Moves a player to a warp. With {@link #actingFor}, moving yourself needs only Hytale's {@code warp go}
     * permission; moving another player also passes the same Teleport checks as Teleport and Bring: the Teleport right,
     * and a protected admin is refused.
     *
     * @return the name of the warp, or why not
     */
    CompletableFuture<Result<String>> go(PlayerId player, String warp);

    /**
     * Sets a warp where the player stands, with the player's facing. With {@link #actingFor} only for the player
     * acting.
     *
     * @param replace whether to overwrite a warp of that name; without it a name in use is refused
     * @return the name of the warp, or why not
     */
    CompletableFuture<Result<String>> set(PlayerId player, String warp, boolean replace);

    /** @return the name of the warp, or why not */
    CompletableFuture<Result<String>> remove(String warp);
}
