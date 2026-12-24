package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * An item was put in a player's "Waiting for you" list, or replaced there.
 *
 * @param player the player
 * @param itemId the item's id, for example {@code vampires:invite}
 * @since API 2.8.0
 */
public record WaitingPosted(PlayerId player, String itemId) implements DomainEvent {}
