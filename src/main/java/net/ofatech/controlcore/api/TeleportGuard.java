package net.ofatech.controlcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/**
 * A mod's own travel rule, such as an arena nobody may teleport into or a jail nobody may leave.
 *
 * <p>It runs on a world's own thread or on the shared timer, and everything else waits for it. Answer fast and never
 * wait for anything.
 *
 * @since API 2.11.0
 */
@FunctionalInterface
public interface TeleportGuard {

    /**
     * Whether {@code traveller} may go from {@code from} to {@code to}, where {@code other} stands. Asked when a request
     * is accepted and again before the move. Throwing counts as no.
     */
    boolean mayTravel(PlayerId traveller, PlayerId other, BlockSpot from, BlockSpot to);

    /**
     * Why {@code traveller} may not leave from {@code from}. Asked only right after this guard said no (an answer that
     * threw is not asked), and only this guard: the guards after it are not asked at all. It runs in the same place as
     * {@link #mayTravel}, so answer fast and never wait for anything.
     *
     * <p>The reason is told only to the traveller, once per request, so write it in the traveller's language. The
     * other player, who may be a stranger, is never given it and only reads the general sentence "You can't teleport
     * there". For that reason this is given neither the other player nor the destination: a reason built from them
     * could say where the other player is. A mod can still look that up itself; don't. A refusal about the destination
     * (such as an arena nobody may enter) therefore gives no reason here. Ghosts and stranded players are a
     * {@link PlayerGuard}'s, with {@link PlayerGuard#reason}; this is for "no right to this place".
     *
     * <p>The text is cut to one line of at most 200 characters. Throwing, or an empty answer, gives no reason. Guards
     * written before 2.17.0 give none.
     *
     * @param traveller the player who would move
     * @param from where they stand
     * @return the reason, or empty for none
     * @since API 2.17.0
     */
    default Optional<String> reasonFor(PlayerId traveller, BlockSpot from) {
        return Optional.empty();
    }
}
