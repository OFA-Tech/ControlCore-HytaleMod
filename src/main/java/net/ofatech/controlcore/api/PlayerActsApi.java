package net.ofatech.controlcore.api;

import java.util.Set;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * "May this player act?": mods say that a player is stopped, and ControlCore takes away what it controls. Get it with
 * {@link ControlCoreApi#playerActs()}. Admins are never stopped from commands, travel and messages, and an admin with
 * admin mode on keeps access to land. The console is not a player and is never stopped.
 *
 * @since API 2.14.0
 */
public interface PlayerActsApi {

    /**
     * The same, limited to what {@code player} may do as themselves: {@link #may} answers only about them, and
     * {@link #guard} is refused, as a guard is a mod's own rule.
     *
     * @param player the player
     * @return the restricted API
     */
    PlayerActsApi actingFor(PlayerId player);

    /**
     * Registers a guard. Close the returned handle to remove it. Several guards stack: one {@code false} stops the
     * player, and the commands of every guard that is stopping the player stay allowed.
     *
     * @param modId the mod's id, shown in the log and in Health when its guard fails
     * @param guard the rule
     * @param wayOut commands, with their subcommands, that a {@link PlayerAct#COMMAND}-stopped player may still run,
     *     such as {@code "ghost return"}; may be empty, as a screen button is not a command
     * @return the handle that removes the guard
     * @throws UnsupportedOperationException when called through {@link #actingFor}
     */
    Subscription guard(String modId, PlayerGuard guard, Set<String> wayOut);

    /**
     * Whether ControlCore lets this player do this now, with every guard and the exemption of admins counted. It lets a
     * shop or another mod honour the same answer.
     *
     * @param player the player
     * @param act what they want to do
     * @return {@code true} if they may; {@code false} if this API may not ask about that player
     */
    boolean may(PlayerId player, PlayerAct act);
}
