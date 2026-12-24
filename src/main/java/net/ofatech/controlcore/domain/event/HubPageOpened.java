package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A player opened a page of the hub, or changed to it.
 *
 * @param player the player
 * @param pageId the page's id, for example {@code controlcore:mods}
 * @since API 2.8.0
 */
public record HubPageOpened(PlayerId player, String pageId) implements DomainEvent {}
