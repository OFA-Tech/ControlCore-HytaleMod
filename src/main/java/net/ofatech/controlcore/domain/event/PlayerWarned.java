package net.ofatech.controlcore.domain.event;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

/** A warning was saved. The step is present only if it ran. Contains no reason or staff identity. */
public record PlayerWarned(String id, PlayerId player, int count, Optional<String> step) implements DomainEvent {}
