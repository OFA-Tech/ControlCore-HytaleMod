package net.ofatech.controlcore.domain.model.block;

import net.ofatech.controlcore.domain.guard.Guard;

/**
 * Items that come out of a broken block.
 *
 * @param itemId the item's id
 * @param amount how many
 * @since API 2.10.0
 */
public record BlockDrop(String itemId, int amount) {

    /**
     * Creates a drop.
     *
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the item id is blank
     */
    public BlockDrop {
        Guard.notBlank(itemId, "itemId");
    }
}
