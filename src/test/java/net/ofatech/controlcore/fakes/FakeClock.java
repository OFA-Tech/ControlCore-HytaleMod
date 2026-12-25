package net.ofatech.controlcore.fakes;

import java.time.Duration;
import java.time.Instant;
import net.ofatech.controlcore.domain.ports.system.Clock;

public final class FakeClock implements Clock {

    public Instant now = Instant.parse("2026-10-18T12:00:00Z");

    private final Instant started = now;
    private Duration setBack = Duration.ZERO;

    /** Somebody sets the wall clock back; time itself goes on. */
    public void setBack(Duration by) {
        now = now.minus(by);
        setBack = setBack.plus(by);
    }

    public long nanos() {
        return Duration.between(started, now.plus(setBack)).toNanos();
    }

    @Override
    public Instant now() {
        return now;
    }
}
