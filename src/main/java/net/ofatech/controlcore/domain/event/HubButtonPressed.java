package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A player used a button, switch, slider, dropdown or field on a mod's hub page, and the page's code ran.
 *
 * @param player the player
 * @param pageId the page's id, for example {@code vampires:clan}
 * @param elementId the button or control
 * @since API 2.8.0
 */
public record HubButtonPressed(PlayerId player, String pageId, String elementId) implements DomainEvent {}
