package net.ofatech.controlcore.fakes;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.ports.game.Scheduler;

public final class FakeScheduler implements Scheduler {

    public static final class Entry {
        public final Duration delay;
        public final Duration period;
        public final Runnable work;
        public boolean cancelled;
        public boolean beside;

        Entry(Duration delay, Duration period, Runnable work) {
            this.delay = delay;
            this.period = period;
            this.work = work;
        }
    }

    public final List<Entry> entries = new CopyOnWriteArrayList<>();

    @Override
    public ScheduledTask schedule(Duration initialDelay, Duration period, Runnable work) {
        return add(new Entry(initialDelay, period, work));
    }

    @Override
    public ScheduledTask scheduleBeside(Duration initialDelay, Duration period, Runnable work) {
        Entry entry = new Entry(initialDelay, period, work);
        entry.beside = true;
        return add(entry);
    }

    public void runBeside() {
        entries.stream().filter(e -> !e.cancelled && e.beside).forEach(e -> e.work.run());
    }

    @Override
    public ScheduledTask runLater(Duration delay, Runnable work) {
        return add(new Entry(delay, null, work));
    }

    public boolean holdApart;
    public Error cancelThrows;
    public Error apartThrows;
    public final List<Runnable> held = new CopyOnWriteArrayList<>();
    public boolean apartOnThreads;
    public final List<Thread> threads = new CopyOnWriteArrayList<>();
    public final ReentrantLock turn = new ReentrantLock(true);

    @Override
    public void runApart(Runnable work) {
        Error refused = apartThrows;
        if (refused != null) {
            apartThrows = null;
            throw refused;
        }
        if (apartOnThreads) {
            threads.add(Thread.ofVirtual().start(work));
        } else if (holdApart) {
            held.add(work);
        } else {
            work.run();
        }
    }

    public void runAll() {
        entries.stream().filter(e -> !e.cancelled).forEach(e -> {
            if (e.period == null) {
                e.cancelled = true;
            }
            if (e.beside) {
                e.work.run();
                return;
            }
            turn.lock();
            try {
                e.work.run();
            } finally {
                turn.unlock();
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

    private ScheduledTask add(Entry entry) {
        entries.add(entry);
        return () -> {
            entry.cancelled = true;
            if (cancelThrows != null) {
                throw cancelThrows;
            }
        };
    }
}
