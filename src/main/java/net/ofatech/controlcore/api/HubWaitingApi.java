package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.result.Result;

/**
 * What waits for a player's answer. Get it from {@link HubApi#waiting()}.
 *
 * <p>Items are saved with the player, so they are still there after a restart, and a player may be offline when one is
 * posted. The mod hears the answer with {@link net.ofatech.controlcore.domain.event.WaitingAnswered}.
 *
 * @since API 2.8.0
 */
public interface HubWaitingApi {

    /**
     * The same API with one player's rights: {@link #of} and {@link #answer} are for the acting player themself;
     * {@link #post}, {@link #update} and {@link #withdraw} are for admins. A refused call that returns a {@link Result}
     * fails with {@code Hub.Forbidden}, a refused {@code of} answers an empty list and a refused {@code withdraw} does
     * nothing. Rights are checked at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     * @since API 2.14.0
     */
    HubWaitingApi actingFor(PlayerId player);

    /**
     * Adds an item, or replaces the player's item with the same id.
     *
     * @param player the player who should answer
     * @param item the item
     * @return success, or {@code Saves.Protected} if the player's items cannot be saved now
     */
    Result<Void> post(PlayerId player, WaitingItem item);

    /**
     * Changes an item that is still waiting.
     *
     * @param player the player
     * @param item the item as it should be, with the same id
     * @return success, or {@code Hub.UnknownItem} if it was answered, ran out or was never there
     */
    Result<Void> update(PlayerId player, WaitingItem item);

    /**
     * Takes an item away without an answer. Does nothing if it is not there.
     *
     * @param player the player
     * @param itemId the item's id
     */
    void withdraw(PlayerId player, String itemId);

    /**
     * What waits for a player.
     *
     * @param player the player
     * @return the items, the oldest first, without the ones that ran out
     */
    List<WaitingItem> of(PlayerId player);

    /**
     * Answers an item for a player, as if that player chose it.
     *
     * @param player the player the item is for
     * @param itemId the item's id
     * @param answer the id of one of its answers
     * @return success, or {@code Hub.UnknownItem}, {@code Hub.UnknownAnswer}, or {@code Hub.ModMissing} if the item's mod
     *     is not running; the item then stays
     */
    Result<Void> answer(PlayerId player, String itemId, String answer);
}
