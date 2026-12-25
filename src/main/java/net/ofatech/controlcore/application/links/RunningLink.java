package net.ofatech.controlcore.application.links;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.ServerConfigChanged;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.ports.system.Log;

/** One run of a link, from its start until it stops. Starting again makes a new one. */
final class RunningLink implements LinkContext {

    static final int MAX_FAILURES = 5;

    /** One listener, one offered service, or run(). Each counts its own failures, so a working part cannot hide a broken one. */
    final class Part {

        private final String name;
        private final AtomicInteger failures = new AtomicInteger();
        private final AtomicBoolean reported = new AtomicBoolean();

        private final boolean holdsValues;

        private Part(String name) {
            this(name, false);
        }

        private Part(String name, boolean holdsValues) {
            this.name = name;
            this.holdsValues = holdsValues;
        }

        void run(Runnable work) {
            if (stopped) {
                return;
            }
            try {
                work.run();
                succeeded();
            } catch (Throwable e) {
                Failures.throwIfFatal(e);
                failed(e);
            }
        }

        void succeeded() {
            if (failures.get() != 0) {
                failures.set(0);
            }
        }

        void failed(Throwable cause) {
            if (stopped) {
                return;
            }
            if (holdsValues) {
                cause = Failures.withoutText(cause);
            }
            int inARow = failures.incrementAndGet();
            if (inARow == MAX_FAILURES) {
                tooManyFailures.accept(cause);
            } else if (reported.compareAndSet(false, true)) {
                log.error(
                        "Link " + id + " failed in " + name + "; after " + MAX_FAILURES
                                + " failures in a row it is switched off",
                        cause);
            }
        }
    }

    private final String id;
    private final Set<Class<?>> offered;
    private final Services services;
    private final ControlCoreEvents events;
    private final Log log;
    private final Consumer<Throwable> tooManyFailures;
    private final Part directWork = new Part("its own work");
    private final List<Runnable> handles = new ArrayList<>();
    private final List<Runnable> cleanups = new ArrayList<>();
    private volatile boolean stopped;

    RunningLink(
            String id,
            Set<Class<?>> offered,
            Services services,
            ControlCoreEvents events,
            Log log,
            Consumer<Throwable> tooManyFailures) {
        this.id = id;
        this.offered = offered;
        this.services = services;
        this.events = events;
        this.log = log;
        this.tooManyFailures = tooManyFailures;
    }

    String id() {
        return id;
    }

    @Override
    public <E extends DomainEvent> void subscribe(Class<E> type, Consumer<? super E> listener) {
        Guard.notNull(type, "type");
        Guard.notNull(listener, "listener");
        whileRunning(handles, () -> {
            Part part = new Part(
                    "a listener for " + type.getSimpleName(),
                    // These carry values, and a mod's message can quote them.
                    type.isAssignableFrom(SettingChanged.class) || type.isAssignableFrom(ServerConfigChanged.class));
            Subscription subscription = events.subscribe(type, event -> part.run(() -> listener.accept(event)));
            return subscription::close;
        });
    }

    @Override
    public <S> void offer(Class<S> service, int priority, S provider) {
        Guard.notNull(service, "service");
        Guard.notNull(provider, "provider");
        Part part = new Part("the service " + service.getSimpleName());
        Services.Offer offer = new Services.Offer(this, part, SettingId.of(id).namespace(), priority, provider);
        whileRunning(handles, () -> {
            offered.add(service);
            services.add(service, offer);
            return () -> services.remove(service, offer);
        });
    }

    @Override
    public void onStop(Runnable cleanup) {
        Guard.notNull(cleanup, "cleanup");
        whileRunning(cleanups, () -> cleanup);
    }

    @Override
    public void run(Runnable work) {
        directWork.run(work);
    }

    void stop() {
        List<Runnable> undo;
        synchronized (this) {
            if (stopped) {
                return;
            }
            stopped = true;
            undo = new ArrayList<>(handles);
            undo.addAll(cleanups.reversed());
        }
        for (Runnable step : undo) {
            try {
                step.run();
            } catch (Throwable e) {
                log.error("Link " + id + " did not clean up everything", e);
                Failures.throwIfFatal(e);
            }
        }
    }

    private synchronized void whileRunning(List<Runnable> undo, Supplier<Runnable> work) {
        if (stopped) {
            throw new IllegalStateException("Link " + id + " has stopped");
        }
        undo.add(work.get());
    }
}
