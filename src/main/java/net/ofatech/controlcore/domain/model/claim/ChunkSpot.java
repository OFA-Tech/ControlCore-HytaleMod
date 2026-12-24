package net.ofatech.controlcore.domain.model.claim;

import net.ofatech.controlcore.domain.guard.Guard;

/**
 * One chunk of a world: 32 x 32 blocks, from the bottom to the top.
 *
 * @param world the world's name
 * @param x the chunk's x, which is the block x divided by 32 and rounded down
 * @param z the chunk's z, counted the same way
 * @since API 2.10.0
 */
public record ChunkSpot(String world, int x, int z) {

    /** Blocks along one side of a chunk. */
    public static final int SIZE = 32;

    /**
     * Creates a spot.
     *
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the world is blank
     */
    public ChunkSpot {
        Guard.notBlank(world, "world");
    }

    /**
     * The chunk a block is in.
     *
     * @param world the world's name
     * @param blockX the block's x
     * @param blockZ the block's z
     * @return the chunk
     */
    public static ChunkSpot ofBlock(String world, int blockX, int blockZ) {
        return new ChunkSpot(world, Math.floorDiv(blockX, SIZE), Math.floorDiv(blockZ, SIZE));
    }
}
