package net.ofatech.controlcore.domain.guard;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.function.LongSupplier;
import net.ofatech.controlcore.domain.ports.system.Log;

/**
 * A failure that comes back run after run is logged in full once, then counted in at most one line a minute. A new kind
 * of error is logged in full once; a known one again only after a good run, and at most once a minute.
 */
public final class RepeatedFailure {

    private static final long MINUTE = Duration.ofMinutes(1).toNanos();
    private static final int KINDS = 8;

    private final LongSupplier nanos;
    private final Set<String> seen = new HashSet<>();
    private boolean recovered;
    private long full;
    private long told;
    private int repeats;

    public RepeatedFailure(LongSupplier nanos) {
        this.nanos = nanos;
    }

    public synchronized void succeeded() {
        recovered = true;
    }

    /** Never throws: a timer whose log fails has to go on. */
    public synchronized void log(Log log, String message, Throwable failure) {
        try {
            long now = nanos.getAsLong();
            StackTraceElement[] stack = failure.getStackTrace();
            String kind = Failures.kind(failure);
            boolean fresh = seen.size() < KINDS && seen.add(stack.length == 0 ? kind : kind + " at " + stack[0]);
            if (fresh || recovered && now - full >= MINUTE) {
                recovered = false;
                full = now;
                told = now;
                repeats = 0;
                log.error(message, failure);
                return;
            }
            repeats++;
            if (now - told >= MINUTE) {
                log.warn(message + ": " + kind + " again, " + repeats + " times since the last line");
                told = now;
                repeats = 0;
            }
        } catch (Throwable broken) {
            // Nothing is left to say it with.
        }
    }
}
