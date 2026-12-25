package net.ofatech.controlcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.block.BlockActor;
import net.ofatech.controlcore.domain.model.block.BlockChange;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Changes blocks for machines, powers and weather, after asking the claims, the admin's settings and other mods. A placement with no
 * player body there (weather, or a machine whose owner is away) is not put to other mods. Get it
 * from {@link ControlCoreApi#blockChanges()}.
 *
 * <p>Call it on the thread of the block's world. {@code Blocks.Busy} means the limit of this tick is reached: try again
 * in the next one. After any other refusal wait at least a second before you ask again.
 *
 * @since API 2.10.0
 */
public interface BlockChangesApi {

    /**
     * Asks whether a block may be broken, and rolls its drops.
     *
     * @param actor who wants to break it
     * @param at the block, or any part of a large one
     * @return the break to finish in the same tick, or why not
     */
    Result<BlockBreak> prepareBreak(BlockActor actor, BlockSpot at);

    /**
     * Places a block if that is allowed and there is room. Taking the item from your machine is up to you.
     *
     * @param actor who wants to place it
     * @param at where
     * @param blockId the block's id
     * @param rotation the game's number for the rotation; 0 for none
     * @return success once the block is there, or why not
     */
    Result<Void> place(BlockActor actor, BlockSpot at, String blockId, int rotation);

    /**
     * Only asks. For a mod that makes the change itself, in the same tick. It counts for the limit too.
     *
     * <p>For {@link BlockChange.Kind#PLACE} only the spot you name is checked. To place a large block yourself, ask for
     * every cell it takes, or use {@link #place} which does.
     *
     * @param actor who wants to change the block
     * @param at the block
     * @param kind what will happen to it
     * @return success if it is allowed, or why not
     */
    Result<Void> ask(BlockActor actor, BlockSpot at, BlockChange.Kind kind);

    /**
     * Lets your mod refuse changes. A guard cannot allow what a claim forbids.
     *
     * @param modId your mod's id
     * @param guard asked before every change
     * @return close it to stop
     */
    Subscription guard(String modId, BlockGuard guard);

    /**
     * The change that is being asked about or made on this thread. Use it in a listener of the game's block events to tell
     * a machine from the player's own hand.
     *
     * @return the change; empty for the player's own work
     */
    Optional<BlockChange> current();
}
