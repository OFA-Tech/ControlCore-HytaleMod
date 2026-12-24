package net.ofatech.controlcore.application.hub;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.ports.system.Clock;

/** A value that is slow to work out, kept for a few seconds and shared by everyone who asks. */
final class Recent<T> {

    private static final Duration KEPT = Duration.ofSeconds(5);

    private final Clock clock;
    private final Supplier<T> source;
    private T value;
    private Instant readAt;

    Recent(Clock clock, Supplier<T> source) {
        this.clock = clock;
        this.source = source;
    }

    synchronized T get() {
        Instant now = clock.now();
        // The clock can be set back, which must not keep an old value.
        if (readAt == null || now.isBefore(readAt) || !now.isBefore(readAt.plus(KEPT))) {
            value = source.get();
            readAt = now;
        }
        return value;
    }
}
