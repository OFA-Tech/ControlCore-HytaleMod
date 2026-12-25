package net.ofatech.controlcore.application.automation;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import net.ofatech.controlcore.api.SchedulerApi;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.guard.RepeatedFailure;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;

@AutoService(SchedulerApi.class)
public final class SchedulerService implements SchedulerApi {

    private final Scheduler scheduler;
    private final Clock clock;
    private final Log log;

    public SchedulerService(Scheduler scheduler, Clock clock, Log log) {
        this.scheduler = scheduler;
        this.clock = clock;
        this.log = log;
    }

    @Override
    public Task later(Duration delay, Runnable work) {
        Objects.requireNonNull(work, "work");
        Scheduler.ScheduledTask task =
                scheduler.runLater(delay.isNegative() ? Duration.ZERO : delay, apart(work, false));
        return task::cancel;
    }

    @Override
    public Task every(Duration period, Runnable work) {
        Objects.requireNonNull(work, "work");
        if (period == null || period.compareTo(Duration.ofSeconds(1)) < 0) {
            throw new IllegalArgumentException("The period must be at least one second");
        }
        Scheduler.ScheduledTask task = scheduler.schedule(period, period, apart(work, true));
        return task::cancel;
    }

    @Override
    public Task dailyAt(LocalTime time, Runnable work) {
        Objects.requireNonNull(work, "work");
        Scheduler.ScheduledTask task = scheduler.schedule(untilNext(time), Duration.ofDays(1), apart(work, true));
        return task::cancel;
    }

    private Runnable apart(Runnable work, boolean repeats) {
        AtomicBoolean running = new AtomicBoolean();
        RepeatedFailure failures = new RepeatedFailure(System::nanoTime);
        Runnable own = () -> {
            try {
                work.run();
                failures.succeeded();
            } catch (Throwable e) {
                // A repeating timer logs a fatal error here, once; thrown on, it would be logged on every run.
                if (!repeats) {
                    Failures.throwIfFatal(e);
                }
                failures.log(log, "A mod's scheduled task failed", e);
            } finally {
                running.set(false);
            }
        };
        return () -> {
            if (!running.compareAndSet(false, true)) {
                return;
            }
            boolean started = false;
            try {
                scheduler.runApart(own);
                started = true;
            } finally {
                if (!started) {
                    running.set(false);
                }
            }
        };
    }

    Duration untilNext(LocalTime time) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.now(), ZoneId.systemDefault());
        LocalDateTime next = now.toLocalDate().atTime(time);
        if (!next.isAfter(now)) {
            next = next.plusDays(1);
        }
        return Duration.between(now, next);
    }
}
