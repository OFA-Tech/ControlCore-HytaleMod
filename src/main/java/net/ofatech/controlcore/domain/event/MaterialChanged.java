package net.ofatech.controlcore.domain.event;

/**
 * Something about a material changed: it was added or taken out, or one of its values did. Read it again if you keep a
 * copy.
 *
 * @param materialId the material
 * @since API 2.9.0
 */
public record MaterialChanged(String materialId) implements DomainEvent {}
