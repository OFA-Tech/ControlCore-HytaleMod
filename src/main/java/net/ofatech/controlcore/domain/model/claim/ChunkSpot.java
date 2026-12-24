package net.ofatech.controlcore.domain.model.claim;

import java.util.HashSet;
import java.util.Set;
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

    /**
     * The chunks somebody can reach from where they stand. The corners are counted too, so it can name one chunk more.
     *
     * @param world the world's name
     * @param x where they stand
     * @param z where they stand
     * @param reach how many blocks far they reach
     * @return the chunks
     */
    public static Set<ChunkSpot> within(String world, double x, double z, double reach) {
        ChunkSpot from = ofBlock(world, (int) Math.floor(x - reach), (int) Math.floor(z - reach));
        ChunkSpot to = ofBlock(world, (int) Math.floor(x + reach), (int) Math.floor(z + reach));
        Set<ChunkSpot> spots = new HashSet<>();
        for (int chunkX = from.x; chunkX <= to.x; chunkX++) {
            for (int chunkZ = from.z; chunkZ <= to.z; chunkZ++) {
                spots.add(new ChunkSpot(world, chunkX, chunkZ));
            }
        }
        return spots;
    }
}
