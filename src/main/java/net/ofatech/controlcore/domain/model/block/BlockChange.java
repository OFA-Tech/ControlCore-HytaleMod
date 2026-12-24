package net.ofatech.controlcore.domain.model.block;

import java.util.Set;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * One change to a block that a mod wants to make or has made.
 *
 * @param kind what happens to the block
 * @param actor who does it
 * @param at the block; for a large block the one it is counted from
 * @param blockId the block that goes or comes; empty if a mod only asked whether it may place something
 * @param cells every place the block fills
 * @since API 2.10.0
 */
public record BlockChange(Kind kind, BlockActor actor, BlockSpot at, String blockId, Set<BlockSpot> cells) {

    /** What happens to the block. */
    public enum Kind {
        /** The block goes. */
        BREAK,
        /** The block comes. */
        PLACE
    }

    /**
     * Creates a change.
     *
     * @throws net.ofatech.controlcore.domain.guard.DomainException if a value is null
     */
    public BlockChange {
        Guard.notNull(kind, "kind");
        Guard.notNull(actor, "actor");
        Guard.notNull(at, "at");
        Guard.notNull(blockId, "blockId");
        cells = Set.copyOf(Guard.notNull(cells, "cells"));
    }
}
