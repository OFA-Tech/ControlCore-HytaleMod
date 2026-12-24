package net.ofatech.controlcore.domain.ports.game;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockChange;
import net.ofatech.controlcore.domain.model.block.BlockDrop;
import net.ofatech.controlcore.domain.model.block.BlockSpot;

/** The blocks of a world. Everything but {@link #isOnThread} is only for that world's own thread. */
public interface WorldBlocks {

    /** {@code origin} is the cell a large block is counted from. */
    record Standing(String id, int rotation, BlockSpot origin, Set<BlockSpot> cells, boolean hasContent) {}

    /** Whether the server still has this world. Any thread may ask. */
    boolean exists(String world);

    /** False also for a world that does not exist. */
    boolean isOnThread(String world);

    long tick(String world);

    boolean isHere(PlayerId player, String world);

    boolean isLoaded(BlockSpot at);

    /** Empty for air. */
    Optional<Standing> at(BlockSpot at);

    /** Empty if there is no such block or rotation. */
    Optional<Set<BlockSpot>> cells(BlockSpot at, String blockId, int rotation);

    boolean isFree(BlockSpot at, String blockId, int rotation);

    /** Asks the mods that only know the game's own events. */
    boolean othersAllow(BlockChange change, int rotation, Optional<PlayerId> as);

    List<BlockDrop> roll(Standing block);

    /** Drops nothing. */
    boolean remove(Standing block);

    boolean place(BlockSpot at, String blockId, int rotation);
}
