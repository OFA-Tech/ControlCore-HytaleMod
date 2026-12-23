package net.ofatech.controlcore.domain.ports.game;

import java.time.Duration;

public interface Scheduler {

    ScheduledTask schedule(Duration initialDelay, Duration period, Runnable work);

    ScheduledTask runLater(Duration delay, Runnable work);

    /** Runs work now on a thread of its own, so it cannot hold up other timed work. A failure is logged. */
    void runApart(Runnable work);

    @FunctionalInterface
    interface ScheduledTask {
        void cancel();
    }
}
