package net.ofatech.controlcore.domain.model.moderation;

import java.time.Instant;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

/** A note about a player that staff wrote; the player never sees it. {@code staff} is empty for the console. */
public record StaffNote(String id, Instant at, PlayerId player, Optional<PlayerId> staff, String text) {}
