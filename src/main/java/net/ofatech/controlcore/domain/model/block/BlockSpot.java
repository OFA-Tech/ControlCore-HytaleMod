package net.ofatech.controlcore.domain.model.block;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;

/**
 * The place of one block.
 *
 * @param world the world's name
 * @param x the block's x
 * @param y the block's y
 * @param z the block's z
 * @since API 2.10.0
 */
public record BlockSpot(String world, int x, int y, int z) {

    /**
     * Creates a spot.
     *
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the world is blank
     */
    public BlockSpot {
        Guard.notBlank(world, "world");
    }

    /**
     * The chunk this block is in, which is what claims are made of.
     *
     * @return the chunk
     */
    public ChunkSpot chunk() {
        return ChunkSpot.ofBlock(world, x, z);
    }
}
