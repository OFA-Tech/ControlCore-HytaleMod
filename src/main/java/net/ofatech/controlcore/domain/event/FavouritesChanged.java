package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A player's favourites on Home were added to, reordered or removed from.
 *
 * @param player the player
 * @since API 2.8.0
 */
public record FavouritesChanged(PlayerId player) implements DomainEvent {}
