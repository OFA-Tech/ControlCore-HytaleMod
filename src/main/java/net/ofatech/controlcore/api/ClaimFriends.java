package net.ofatech.controlcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.Trust;

/**
 * For a mod with groups or families: lets friends of an owner into that owner's claims. Offer it with
 * {@link LinkContext#offer}. It can only add trust, and only in claims of players. If it fails, it adds none.
 *
 * @since API 2.10.0
 */
@FunctionalInterface
public interface ClaimFriends {

    /**
     * What a player may do in the claims of an owner. It is asked often and on any thread, so answer from memory.
     *
     * @param owner the owner of the claim
     * @param player the player who wants to do something there
     * @return what they may do; empty for no more than without this mod
     */
    Optional<Trust> trust(PlayerId owner, PlayerId player);
}
