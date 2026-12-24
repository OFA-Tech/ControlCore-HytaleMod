package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;

final class CombatTimes {

    private static final Duration FALLBACK_DELAY = Duration.ofSeconds(5);

    private final Map<PlayerId, Instant> until = new ConcurrentHashMap<>();

    void hit(PlayerId player, Duration delay, Instant now) {
        until.values().removeIf(end -> !end.isAfter(now));
        until.put(player, now.plus(delay == null || delay.isZero() ? FALLBACK_DELAY : delay));
    }

    boolean inCombat(PlayerId player, Instant now) {
        return until.getOrDefault(player, Instant.MIN).isAfter(now);
    }
}
