package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A player answered an item. It is no longer in the list.
 *
 * @param player the player
 * @param itemId the item's id, for example {@code vampires:invite}
 * @param answer the id of the chosen answer
 * @since API 2.8.0
 */
public record WaitingAnswered(PlayerId player, String itemId, String answer) implements DomainEvent {}
