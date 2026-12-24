package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * An item ran out before the player answered. Sent within half a minute if the player is online, otherwise after the player
 * joins again.
 *
 * @param player the player
 * @param itemId the item's id, for example {@code vampires:invite}
 * @since API 2.8.0
 */
public record WaitingRanOut(PlayerId player, String itemId) implements DomainEvent {}
