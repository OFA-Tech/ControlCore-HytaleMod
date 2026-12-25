package net.ofatech.controlcore.api;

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
}
