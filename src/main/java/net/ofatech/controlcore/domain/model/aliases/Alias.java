package net.ofatech.controlcore.domain.model.aliases;

import java.time.Instant;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

/** A server-wide short name for a command, such as {@code home} for {@code warp go spawn}. */
public record Alias(String name, String command, Optional<PlayerId> by, Instant at) {}
