package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A player left a page of the hub: they changed to another page, closed the hub or left the server.
 *
 * @param player the player
 * @param pageId the page's id, for example {@code controlcore:mods}
 * @since API 2.8.0
 */
public record HubPageClosed(PlayerId player, String pageId) implements DomainEvent {}
