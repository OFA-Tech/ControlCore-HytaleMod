package net.ofatech.controlcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Tracked;

/**
 * "Track on HUD": each player sees at most one box, with what one mod gave them. ControlCore draws it, at most once a
 * second, and calls no mod code to do so. It stays until the player stops it (Home or {@code /cc-untrack}), a mod
 * tracks something else, or the mod ends it. It survives leaving and joining again, not a server restart: track again
 * on join only for a player who had chosen it. Players can hide it ({@code controlcore:tracked}).
 * Get it with {@link HubApi#tracking()}.
 *
 * @since API 2.13.0
 */
public interface HubTrackingApi {

    /**
     * The same API with one player's rights: {@link #of} and {@link #end} are for the acting player themself (like
     * {@code /cc-untrack}); {@link #track} and {@link #update} are for admins. A refused call does nothing, and a
     * refused {@code of} answers empty. Rights are checked at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     * @since API 2.14.0
     */
    HubTrackingApi actingFor(PlayerId player);

    /**
     * Shows a box in place of whatever the player tracks. Call it only as the answer to the player's own click.
     *
     * @param player the player
     * @param tracked what to show
     */
    void track(PlayerId player, Tracked tracked);

    /**
     * Changes the box. Does nothing if the player tracks something else or nothing.
     *
     * @param player the player
     * @param id the id that was tracked
     * @param tracked what to show now, with the same id
     * @throws net.ofatech.controlcore.domain.guard.DomainException if {@code tracked} has another id
     */
    void update(PlayerId player, String id, Tracked tracked);

    /**
     * Takes the box away. Does nothing if the player tracks something else or nothing.
     *
     * @param player the player
     * @param id the id that was tracked
     */
    void end(PlayerId player, String id);

    /**
     * What a player tracks.
     *
     * @param player the player
     * @return the id; empty if nothing
     */
    Optional<String> of(PlayerId player);
}
