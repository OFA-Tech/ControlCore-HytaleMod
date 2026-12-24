package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.block.BlockChange;

/**
 * A mod changed a block through {@link net.ofatech.controlcore.api.BlockChangesApi}. Not sent for the player's own hand.
 *
 * @param change what was changed, and by whom
 * @since API 2.10.0
 */
public record BlockChanged(BlockChange change) implements DomainEvent {}
