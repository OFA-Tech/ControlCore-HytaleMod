package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.server.SlowdownStatus;

/**
 * Slowdown protection lowered, restored or was paused.
 *
 * @param status how it is now
 * @since API 2.11.0
 */
public record SlowdownChanged(SlowdownStatus status) implements DomainEvent {}
