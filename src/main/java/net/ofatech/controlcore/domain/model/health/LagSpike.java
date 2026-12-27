package net.ofatech.controlcore.domain.model.health;

import java.time.Instant;

/**
 * One recorded lag spike: a continuous period in which a world was below the TPS or tick-millisecond limit.
 *
 * @param world the world's name
 * @param start when the spike began
 * @param end when the spike ended (null while still open)
 * @param lengthSeconds the spike's length in whole seconds
 * @param lowestTps the lowest TPS seen during the spike
 * @param worstTickMillis the slowest single tick during the spike
 * @param players players online at the worst moment
 * @param entities entities in the world at the worst moment
 * @param during what ControlCore was doing at the worst moment: {@code backup}, {@code restart},
 *     {@code slowdown}, {@code automation}, or empty
 * @since API 2.25.0
 */
public record LagSpike(
        String world,
        Instant start,
        Instant end,
        int lengthSeconds,
        double lowestTps,
        double worstTickMillis,
        int players,
        int entities,
        String during) {}
