package net.ofatech.controlcore.domain.event;

/**
 * The server has finished starting: every mod is set up and the worlds are loaded. Sent once.
 *
 * @since API 2.7.0
 */
public record ServerStarted() implements DomainEvent {}
