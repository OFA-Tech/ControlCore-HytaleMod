package net.ofatech.controlcore.fakes;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.ofatech.controlcore.domain.ports.game.Scheduler;

public final class FakeScheduler implements Scheduler {

    public static final class Entry {
        public final Duration delay;
        public final Duration period;
        public final Runnable work;
        public boolean cancelled;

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
    public ScheduledTask runLater(Duration delay, Runnable work) {
        return add(new Entry(delay, null, work));
    }

    public boolean holdApart;
    public final List<Runnable> held = new CopyOnWriteArrayList<>();

    @Override
    public void runApart(Runnable work) {
        if (holdApart) {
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
            e.work.run();
        });
    }

    private ScheduledTask add(Entry entry) {
        entries.add(entry);
        return () -> entry.cancelled = true;
    }
}
