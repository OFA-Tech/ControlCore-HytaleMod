package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A player has another look now, because they chose one or went back to the server's default.
 *
 * @param player the player
 * @param id the look's id, for example {@code blood-moon}
 * @since API 2.8.0
 */
public record ThemeChosen(PlayerId player, String id) implements DomainEvent {}
