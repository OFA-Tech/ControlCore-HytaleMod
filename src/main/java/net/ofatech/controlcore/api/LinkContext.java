package net.ofatech.controlcore.api;

import java.util.function.Consumer;
import net.ofatech.controlcore.domain.event.DomainEvent;

/**
 * What a running link works with. Everything set up here is undone when the link stops. After that, every method except
 * {@link #run(Runnable)} throws {@link IllegalStateException}.
 *
 * <p>Failures ({@link RuntimeException} and {@link LinkageError}) in its listeners, its services and {@link #run(Runnable)}
 * count against the link. Every listener and every offered service counts its own, and so does all work given to
 * {@link #run(Runnable)} together. Five in a row in any one of them switch the link off until a restart, until an admin
 * turns its switch off and on, or until a mod it needs is reloaded.
 *
 * <p>A link also stops when a mod it needs is unloaded, up to 5 seconds later, and starts again when the mod is back. So it
 * can start and stop on any thread, and its cleanup must not count on the other mod still being there.
 *
 * @since API 2.7.0
 */
public interface LinkContext {

    /**
     * Listens to an event while the link is on.
     *
     * @param type the event's class
     * @param listener called on the publisher's thread, so it must be quick
     * @param <E> the event type
     */
    <E extends DomainEvent> void subscribe(Class<E> type, Consumer<? super E> listener);

    /**
     * Offers a service to every mod while the link is on. Do this first in {@code start}: a link that fails before it offered
     * a service is not named in {@link Answers#failedLinks()}.
     *
     * @param service the service's interface, which is its key
     * @param priority the higher one is asked first; 0 is normal
     * @param provider answers the questions, on any thread, so it must be quick and safe to call from several threads
     * @param <S> the service type
     */
    <S> void offer(Class<S> service, int priority, S provider);

    /**
     * Runs work now on this thread, counting a failure against the link instead of throwing it. Does nothing once the link has
     * stopped.
     *
     * @param work the work
     */
    void run(Runnable work);

    /**
     * Adds work for when the link stops, after its listeners and services are gone. The last added runs first.
     *
     * @param cleanup the work
     */
    void onStop(Runnable cleanup);
}
