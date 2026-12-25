package net.ofatech.controlcore.domain.ports.game;

import java.time.Duration;
import java.util.function.Supplier;

public interface Scheduler {

    ScheduledTask schedule(Duration initialDelay, Duration period, Runnable work);

    ScheduledTask runLater(Duration delay, Runnable work);

    /** Repeats work without taking turns, for a watcher that must run while another timer is stuck. */
    ScheduledTask scheduleBeside(Duration initialDelay, Duration period, Runnable work);

    /** Runs work now on a thread of its own, so it cannot hold up other timed work. A failure is logged. */
    void runApart(Runnable work);

    /** Runs work taking turns with the timed work, for work that came apart and touches what the timers touch. */
    <T> T inTurn(Supplier<T> work);

    @FunctionalInterface
    interface ScheduledTask {
        void cancel();
    }
}
