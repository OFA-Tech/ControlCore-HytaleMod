package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A player's Guide bookmarks were added to or removed from.
 *
 * @param player the player
 * @since API 2.16.0
 */
public record GuideBookmarksChanged(PlayerId player) implements DomainEvent {}
