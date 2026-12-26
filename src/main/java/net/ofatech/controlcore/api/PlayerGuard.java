package net.ofatech.controlcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A mod's own rule that a player is stopped, such as a ghost or a stranded player. ControlCore then takes away what it
 * controls, one {@link PlayerAct} at a time.
 *
 * <p>It runs on any thread, on several at once: the network thread for commands and world threads for blocks. Answer
 * from memory and never wait: a slow guard stalls that thread. Any one guard that says no stops the player.
 *
 * @since API 2.14.0
 */
@FunctionalInterface
public interface PlayerGuard {

    /**
     * Whether {@code player} may do {@code act} now. {@code false} stops the player. Throwing or answering {@code null}
     * counts as {@code false} for {@link PlayerAct#CLAIM_TRUST}, which protects land, and as {@code true} for the other
     * acts, so a broken mod never locks everybody out.
     *
     * @param player the player
     * @param act what they want to do
     * @return {@code false} to stop them; {@code null} counts as a failure
     */
    Boolean mayAct(PlayerId player, PlayerAct act);

    /**
     * Why the player is stopped, as one short line the player sees. Only asked after {@link #mayAct} said no.
     *
     * @param player the player
     * @param act what they wanted to do
     * @return the reason, or empty
     */
    default Optional<String> reason(PlayerId player, PlayerAct act) {
        return Optional.empty();
    }
}
