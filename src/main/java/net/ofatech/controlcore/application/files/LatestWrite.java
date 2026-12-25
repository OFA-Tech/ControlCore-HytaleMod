package net.ofatech.controlcore.application.files;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.guard.RepeatedFailure;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;

/** Writes the newest value off the caller's thread, one write at a time, so an older one never lands on a newer. */
public final class LatestWrite<T> {

    public static final Duration AT_STOP = Duration.ofSeconds(3);

    private static final Duration RETRY_AFTER = Duration.ofMinutes(1);

    private final String what;
    private final Predicate<T> save;
    private final Scheduler scheduler;
    private final Clock clock;
    private final Log log;
    /** Held across a write. The monitor of this object is not. */
    private final Object writing = new Object();

    private final RepeatedFailure failures = new RepeatedFailure(System::nanoTime);

    private T pending;
    private Runnable then;
    private Instant failedAt;
    private boolean failing;
    private Runnable unsavedChanged = () -> {};

    public LatestWrite(String what, Predicate<T> save, Scheduler scheduler, Clock clock, Log log) {
        this.what = what;
        this.save = save;
        this.scheduler = scheduler;
        this.clock = clock;
        this.log = log;
    }

    /** Whether a save failed and the newest value is not on disk yet. */
    public synchronized boolean unsaved() {
        return failing && pending != null;
    }

    public void onUnsavedChange(Runnable listener) {
        unsavedChanged = listener;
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
                failed();
            }
        }
    }

    private void failed() {
        boolean was;
        synchronized (this) {
            was = unsaved();
            failedAt = clock.now();
            failing = true;
        }
        tell(was);
    }

    private void tell(boolean was) {
        if (was != unsaved()) {
            unsavedChanged.run();
        }
    }

    /** A save that throws is a failed save; only a fatal error goes on. */
    private boolean write(T value) {
        try {
            boolean saved = save.test(value);
            if (saved) {
                failures.succeeded();
            }
            return saved;
        } catch (Throwable e) {
            failures.log(log, what + " could not be written", e);
            if (value == pendingValue()) {
                failed();
            }
            Failures.throwIfFatal(e);
            return false;
        }
    }

    private synchronized T pendingValue() {
        return pending;
    }

    /** Writes on this thread, for what must be on disk before the caller goes on. */
    public boolean now(T value) {
        boolean was;
        synchronized (writing) {
            T older = pendingValue();
            if (!write(value)) {
                return false;
            }
            synchronized (this) {
                was = unsaved();
                if (pending == older) {
                    pending = null;
                    failedAt = null;
                    failing = false;
                }
            }
        }
        tell(was);
        return true;
    }

    public void retry() {
        synchronized (this) {
            if (failedAt == null || clock.now().isBefore(failedAt.plus(RETRY_AFTER))) {
                return;
            }
        }
        flush();
    }

    /** At shutdown: a disk that hangs must not hang the stop. */
    public void stop(Duration limit) {
        Thread last = Thread.ofVirtual().start(this::flush);
        try {
            last.join(limit);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (pendingValue() != null) {
            log.warn(what + " was not written before the server stopped");
        }
    }

    /** Writes on this thread what is still waiting. */
    public void flush() {
        Runnable after = null;
        boolean was = false;
        synchronized (writing) {
            T next = pendingValue();
            if (next == null) {
                return;
            }
            if (!write(next)) {
                failed();
                return;
            }
            synchronized (this) {
                was = unsaved();
                // A newer value keeps its own mark, or one whose thread did not start waits for good.
                if (pending == next) {
                    pending = null;
                    failedAt = null;
                    failing = false;
                    after = then;
                    then = null;
                }
            }
        }
        tell(was);
        if (after != null) {
            after.run();
        }
    }
}
