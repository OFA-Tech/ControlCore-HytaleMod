package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/** The receiver accepted; the wait before the move has begun. {@code from} asked, {@code to} was asked. */
public record TeleportRequestAccepted(PlayerId from, PlayerId to) implements DomainEvent {}
