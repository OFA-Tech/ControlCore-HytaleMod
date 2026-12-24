package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.block.BlockDrop;
import net.ofatech.controlcore.domain.result.Result;

/**
 * A block that may be broken in this tick. Get it from {@link BlockChangesApi#prepareBreak}.
 *
 * @since API 2.10.0
 */
public interface BlockBreak {

    /**
     * What the block will give. Only to see whether it fits: nothing is yours before {@link #finish()} succeeded.
     *
     * @return the drops
     */
    List<BlockDrop> preview();

    /**
     * Removes the block and hands over the drops of {@link #preview()}. Nothing falls on the ground.
     *
     * @return the drops, which are yours now. A failure gives nothing: the block changed, the tick is over, or this was
     *     called before.
     */
    Result<List<BlockDrop>> finish();
}
