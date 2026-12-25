package net.ofatech.controlcore.domain.model.server;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * What slowdown protection is doing.
 *
 * @param on whether it is turned on
 * @param speedPercent the slowest world with players, as a share of its own target TPS
 * @param viewDistance the view distance now, in chunks
 * @param normalViewDistance what it goes back to, or 0 when it is not lowered
 * @param worldsWithoutSpawning worlds whose creature spawning it turned off
 * @param pausedUntil until when it lowers nothing
 * @since API 2.11.0
 */
public record SlowdownStatus(
        boolean on,
        int speedPercent,
        int viewDistance,
        int normalViewDistance,
        List<String> worldsWithoutSpawning,
        Optional<Instant> pausedUntil) {}
