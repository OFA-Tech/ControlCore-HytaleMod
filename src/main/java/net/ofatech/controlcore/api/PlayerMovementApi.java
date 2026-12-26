package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Speed and jump of players: the admin's value, and the factors that mods put on top of it, reached through
 * {@link ControlCoreApi#playerMovement()}.
 *
 * <p>Only ControlCore writes a player's speed and jump. The value in force is the game's default times
 * {@code min(admin percent / 100 * every factor, 5.0)}; a frozen player always gets 0. ControlCore leaves a player's
 * movement alone unless an admin changed it, the player is frozen, a mod added a factor, or ControlCore changed that
 * player before. Factors are kept in memory only: a mod adds them again when a player joins.
 *
 * <p>A factor is removed when its handle is closed, when {@link #remove} or {@link #removeAll} is called, when the
 * player leaves, and when the mod is no longer running (ControlCore looks every 10 seconds and drops the factors of a
 * mod missing twice in a row).
 *
 * @since API 2.19.0
 */
public interface PlayerMovementApi {

    /** What a factor changes. */
    enum Stat {
        SPEED,
        JUMP
    }

    /**
     * One factor of one mod on one stat of one player.
     *
     * @param modId the mod that added it, for example {@code acme:moons}
     * @param name the mod's own name for it, for example {@code acme:slow-field}
     * @param player the player it applies to
     * @param stat speed or jump
     * @param factor 0 to 5.0; 1.0 changes nothing, 0 stops the player
     */
    record Multiplier(String modId, String name, PlayerId player, Stat stat, double factor) {}

    /**
     * What is in force for one stat of one player.
     *
     * @param stat speed or jump
     * @param adminPercent the admin's percent: the player's world override, else the server setting (10 to 500)
     * @param frozen whether a freeze holds the player (the ratio is 0 then)
     * @param multipliers the factors in force, in the order they were added
     * @param ratio the ratio to the game's own default that results: 1.0 is unchanged, 0 when frozen, at most 5.0
     */
    record Effective(Stat stat, int adminPercent, boolean frozen, List<Multiplier> multipliers, double ratio) {}

    /**
     * A view for one player: {@link #list} and {@link #effective} answer about that player, and about others only for
     * an admin; {@link #set}, {@link #remove}, {@link #removeAll} and {@link #refresh} throw
     * UnsupportedOperationException.
     *
     * @param player the player acting
     * @return the restricted view
     */
    PlayerMovementApi actingFor(PlayerId player);

    /**
     * Adds or replaces the factor with this (modId, name, player, stat). Close the handle to remove it. A handle only
     * removes the factor its own call put: once a later call replaced the factor (two overlapping fields of one mod),
     * closing the older handle does nothing and the newer factor stays until its own handle is closed.
     *
     * <p>The factor is 0 to 5.0 (0 is allowed and gives 0). The caller clamps to 0..5 before calling: a mod that
     * multiplies its own bonuses first can reach more than 5 or fall below 0, and a refused call leaves the mod's old
     * factor in force. Errors: Movement.BadFactor (below 0, above 5.0 or not finite), Movement.BadName (empty, over 40
     * characters, a control character), Movement.TooMany (16 for one player and stat), Movement.NotOnline,
     * Movement.ModNotRunning.
     *
     * @param modId the mod adding it; it must be running
     * @param name the mod's name for the factor
     * @param player an online player
     * @param stat speed or jump
     * @param factor 0 to 5.0
     * @return a handle that removes the factor when closed, or the error
     */
    Result<Subscription> set(String modId, String name, PlayerId player, Stat stat, double factor);

    /**
     * Removes one factor.
     *
     * @param modId the mod
     * @param name the mod's name for the factor
     * @param player the player
     * @param stat speed or jump
     * @return false if there was none
     */
    boolean remove(String modId, String name, PlayerId player, Stat stat);

    /**
     * Removes every factor of this mod for this player.
     *
     * @param modId the mod
     * @param player the player
     * @return how many were removed
     */
    int removeAll(String modId, PlayerId player);

    /**
     * A mod that has just changed the game's own movement settings of a player (a reset to the defaults, a world
     * rule's jump) calls this in the same world task, so ControlCore writes its value again. Cheap when nothing is
     * managed.
     *
     * @param player the player
     */
    void refresh(PlayerId player);

    /**
     * The factors in force for a player.
     *
     * @param player the player
     * @return the factors of every mod, in the order they were added
     */
    List<Multiplier> list(PlayerId player);

    /**
     * What is in force for one stat of a player.
     *
     * @param player the player
     * @param stat speed or jump
     * @return the admin's percent, the factors and the resulting ratio
     */
    Effective effective(PlayerId player, Stat stat);
}
