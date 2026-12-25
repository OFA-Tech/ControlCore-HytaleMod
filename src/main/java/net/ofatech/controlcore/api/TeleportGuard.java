package net.ofatech.controlcore.api;

import net.ofatech.controlcore.domain.model.PlayerId;

/** A mod's own travel rule, such as an arena nobody may teleport into. */
@FunctionalInterface
public interface TeleportGuard {

    /**
     * Whether {@code traveller} may arrive at this place, where {@code other} stands. Asked on the game's own thread
     * when a request is accepted and again before the move, so answer quickly. Throwing counts as no.
     */
    boolean mayArrive(PlayerId traveller, PlayerId other, String world, int blockX, int blockY, int blockZ);
}
