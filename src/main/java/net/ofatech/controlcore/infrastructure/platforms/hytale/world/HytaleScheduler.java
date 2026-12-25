package net.ofatech.controlcore.infrastructure.platforms.hytale.world;

import com.hypixel.hytale.server.core.task.TaskRegistry;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.guard.RepeatedFailure;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class HytaleScheduler implements Scheduler {

    private final TaskRegistry tasks;
    private final Log log;
    private LongSupplier nanos = System::nanoTime;
    // Hytale runs timed tasks in parallel since 0.8; the services behind them expect one at a time.
    private final ReentrantLock turn = new ReentrantLock(true);

    public HytaleScheduler(TaskRegistry tasks, Log log) {
        this.tasks = tasks;
        this.log = log;
    }

    HytaleScheduler(TaskRegistry tasks, Log log, LongSupplier nanos) {
        this(tasks, log);
        this.nanos = nanos;
    }

    @Override
    public ScheduledTask schedule(Duration initialDelay, Duration period, Runnable work) {
        var future = tasks.scheduleAtFixedRate(
                safe(work, true), initialDelay.toMillis(), period.toMillis(), TimeUnit.MILLISECONDS);
        return () -> future.cancel(false);
    }

    @Override
    public ScheduledTask scheduleBeside(Duration initialDelay, Duration period, Runnable work) {
        // A lock of its own: a fixed-rate task never overlaps itself.
        var future = tasks.scheduleAtFixedRate(
                safe(work, true, new ReentrantLock()),
                initialDelay.toMillis(),
                period.toMillis(),
                TimeUnit.MILLISECONDS);
        return () -> future.cancel(false);
    }

    @Override
    public ScheduledTask runLater(Duration delay, Runnable work) {
        var future = tasks.schedule(safe(work, false), delay.toMillis(), TimeUnit.MILLISECONDS);
        return () -> future.cancel(false);
    }

    @Override
    public void runApart(Runnable work) {
        Thread.ofVirtual().name("ControlCore task").start(() -> {
            try {
                work.run();
            } catch (Throwable e) {
                log.error("A task on its own thread failed", e);
                Failures.throwIfFatal(e);
            }
        });
    }

    @Override
    public <T> T inTurn(Supplier<T> work) {
        turn.lock();
        try {
            return work.get();
        } finally {
            turn.unlock();
        }
    }

    Runnable safe(Runnable work, boolean repeating) {
        return safe(work, repeating, turn);
    }

    private Runnable safe(Runnable work, boolean repeating, ReentrantLock lock) {
        RepeatedFailure failures = new RepeatedFailure(nanos);
        return () -> {
            lock.lock();
            try {
                work.run();
                failures.succeeded();
            } catch (Throwable e) {
                failures.log(log, "A scheduled task failed", e);
                // Hytale never runs a repeating task again after a run that threw, so even a fatal error stays here.
                if (!repeating) {
                    Failures.throwIfFatal(e);
                }
            } finally {
                lock.unlock();
            }
        };
    }
}
