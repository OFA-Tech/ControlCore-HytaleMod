package net.ofatech.controlcore.domain.guard;

import java.time.Duration;
import java.util.function.LongSupplier;
import net.ofatech.controlcore.domain.ports.system.Log;

/** A failure that comes back run after run is logged in full once, then counted in at most one line a minute. */
public final class RepeatedFailure {

    private static final long MINUTE = Duration.ofMinutes(1).toNanos();

    private final LongSupplier nanos;
    private Class<?> kind;
    private long told;
    private int repeats;

    public RepeatedFailure(LongSupplier nanos) {
        this.nanos = nanos;
    }

    public void succeeded() {
        kind = null;
    }

    /** Never throws: a timer whose log fails has to go on. */
    public void log(Log log, String message, Throwable failure) {
        try {
            long now = nanos.getAsLong();
            if (failure.getClass() != kind) {
                kind = failure.getClass();
                told = now;
                repeats = 0;
                log.error(message, failure);
                return;
            }
            repeats++;
            if (now - told >= MINUTE) {
                log.warn(message + ": " + kind.getName() + " again, " + repeats + " times since the last line");
                told = now;
                repeats = 0;
            }
        } catch (Throwable broken) {
            // Nothing is left to say it with.
        }
    }
}
