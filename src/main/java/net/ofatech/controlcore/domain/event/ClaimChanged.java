package net.ofatech.controlcore.domain.event;

/**
 * A land claim was made, changed or deleted. Read it again if you keep a copy.
 *
 * @param claimId the claim
 * @since API 2.10.0
 */
public record ClaimChanged(String claimId) implements DomainEvent {}
