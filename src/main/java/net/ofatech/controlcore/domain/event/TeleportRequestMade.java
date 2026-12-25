package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/** A teleport request was made. A request its receiver ignores is never announced. {@code from} asked, {@code to} was asked. */
public record TeleportRequestMade(PlayerId from, PlayerId to) implements DomainEvent {}
