package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/** A request is over, whether the move happened or not. {@code from} asked, {@code to} was asked. */
public record TeleportRequestEnded(PlayerId from, PlayerId to) implements DomainEvent {}
