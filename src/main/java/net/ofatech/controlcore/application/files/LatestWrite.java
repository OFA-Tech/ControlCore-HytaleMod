package net.ofatech.controlcore.application.files;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;

/** Writes the newest value off the caller's thread, one write at a time, so an older one never lands on a newer. */
public final class LatestWrite<T> {

    private static final Duration RETRY_AFTER = Duration.ofMinutes(1);

    private final Predicate<T> save;
    private final Scheduler scheduler;
    private final Clock clock;
    private final Log log;
    /** Held across a write. The monitor of this object is not. */
    private final Object writing = new Object();

    private T pending;
    private Runnable then;
    private Instant failedAt;

    public LatestWrite(Predicate<T> save, Scheduler scheduler, Clock clock, Log log) {
        this.save = save;
        this.scheduler = scheduler;
        this.clock = clock;
        this.log = log;
    }

    public void later(T value) {
        later(value, null);
    }

    /** {@code after} runs once this value, or a newer one, is on disk. */
    public void later(T value, Runnable after) {
        synchronized (this) {
            pending = value;
            failedAt = null;
            if (after != null) {
                then = after;
            }
        }
        boolean started = false;
        try {
            scheduler.runApart(this::flush);
            started = true;
        } catch (RuntimeException e) {
            log.error("Could not start a write; it is tried again", e);
        } finally {
            if (!started) {
                synchronized (this) {
                    failedAt = clock.now();
                }
            }
        }
    }

    /** Writes on this thread, for what must be on disk before the caller goes on. */
    public boolean now(T value) {
        synchronized (writing) {
            T older;
            synchronized (this) {
                older = pending;
            }
            if (!save.test(value)) {
                return false;
            }
            synchronized (this) {
                if (pending == older) {
                    pending = null;
                    failedAt = null;
                }
            }
            return true;
        }
    }

    public void retry() {
        synchronized (this) {
            if (failedAt == null || clock.now().isBefore(failedAt.plus(RETRY_AFTER))) {
                return;
            }
        }
        flush();
    }

    /** Writes on this thread what is still waiting, as at shutdown. */
    public void flush() {
        Runnable after = null;
        synchronized (writing) {
            T next;
            synchronized (this) {
                next = pending;
            }
            if (next == null) {
                return;
            }
            boolean saved = save.test(next);
            synchronized (this) {
                if (!saved) {
                    failedAt = clock.now();
                    return;
                }
                failedAt = null;
                if (pending == next) {
                    pending = null;
                    after = then;
                    then = null;
                }
            }
        }
        if (after != null) {
            after.run();
        }
    }
}
