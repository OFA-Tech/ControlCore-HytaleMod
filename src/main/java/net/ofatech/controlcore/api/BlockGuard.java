package net.ofatech.controlcore.api;

import net.ofatech.controlcore.domain.model.block.BlockChange;

/**
 * Says whether a block may be changed. Register it with {@link BlockChangesApi#guard(String, BlockGuard)}.
 *
 * <p>It runs on the world's own thread, several times per tick and for several worlds at once. Answer fast and never
 * wait for anything.
 *
 * @since API 2.10.0
 */
@FunctionalInterface
public interface BlockGuard {

    /**
     * Answers for one change.
     *
     * @param change the change a mod wants to make
     * @return {@code true} if you have nothing against it. {@code null} or an error counts as a refusal.
     */
    Boolean mayChange(BlockChange change);
}
