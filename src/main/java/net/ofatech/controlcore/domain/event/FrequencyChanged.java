package net.ofatech.controlcore.domain.event;

/**
 * A frequency was made, changed or deleted. Ask {@code frequencies().find(id)} what it is now.
 *
 * @param frequencyId the frequency
 * @since API 2.10.0
 */
public record FrequencyChanged(String frequencyId) implements DomainEvent {}
