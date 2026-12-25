package net.ofatech.controlcore.api;

import java.util.Collection;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * Players' sessions: first join, last seen and total playtime, saved per player.
 *
 * <pre>{@code
 * api.sessions().find(player).ifPresent(session -> log(session.playtime().toHours() + " h"));
 * }</pre>
 *
 * @since API 2.1.0
 */
public interface SessionsApi {

    /**
     * The same API with one player's rights: the acting player sees their own session, world and combat state; another
     * player's, and {@link #online()}, only with the rights that show the Players list. Without them a read answers
     * empty, an empty list or {@code false}. Rights are checked at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     * @since API 2.14.0
     */
    SessionsApi actingFor(PlayerId player);

    /**
     * Returns a player's session data.
     *
     * @param player the player
     * @return the session, or empty if the player never joined while ControlCore was installed
     */
    Optional<PlayerSession> find(PlayerId player);

    /**
     * Returns the sessions of every online player.
     *
     * @return the online players' sessions
     */
    Collection<PlayerSession> online();

    /**
     * Returns the world a player is in, as last reported by the game.
     *
     * @param player the player
     * @return the world's name, or empty if unknown or offline
     */
    Optional<String> world(PlayerId player);

    /**
     * Whether a player is in combat: they hit, or were hit by, another creature or player within the world's combat
     * delay (Hytale's {@code OutOfCombatDelaySeconds}). Falling, choking and other damage without an attacker do not
     * count.
     *
     * <p>A blocked hit counts. A cancelled hit, or one that does no damage without being blocked, does not.
     *
     * @param player the player
     * @return {@code true} while in combat; it runs on for the rest of the delay if the player leaves
     * @since API 2.7.0
     */
    boolean inCombat(PlayerId player);
}
