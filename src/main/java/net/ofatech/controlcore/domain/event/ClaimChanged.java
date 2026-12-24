package net.ofatech.controlcore.domain.event;

/**
 * A land claim was made, changed or deleted. Read it again if you keep a copy.
 * Also sent when claim files that could not be opened are read later. An admin accepting what is left changes no
 * claim, so it sends nothing.
 *
 * @param claimId the claim
 * @since API 2.10.0
 */
public record ClaimChanged(String claimId) implements DomainEvent {}
