package net.ofatech.controlcore.infrastructure.platforms.hytale;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The answer of a task handed to a world's thread, with a last moment for it to start. The task and the last moment
 * race for one claim: a task that starts is waited for however long it takes, so what it changed is recorded and
 * told; a task that did not start in time never runs, so nothing changes after the answer "failed".
 */
public final class WorldAnswer<T> {

    private final CompletableFuture<T> done;
    private final AtomicBoolean claimed = new AtomicBoolean();

    private WorldAnswer(CompletableFuture<T> done) {
        this.done = done;
    }

    /** The answer is {@code failure} if the task has not started when {@code wait} has passed. */
    public static <T> WorldAnswer<T> giveUpAfter(Duration wait, T failure) {
        return over(new CompletableFuture<>(), wait, failure);
    }

    /** As {@link #giveUpAfter}, for a future the task completes itself. */
    public static <T> WorldAnswer<T> over(CompletableFuture<T> done, Duration wait, T failure) {
        WorldAnswer<T> answer = new WorldAnswer<>(done);
        CompletableFuture.delayedExecutor(wait.toMillis(), TimeUnit.MILLISECONDS)
                .execute(() -> answer.giveUp(failure));
        return answer;
    }

    /**
     * For a task that has started but answers later, through something that may never answer: {@code failure} if
     * there is still no answer after {@code wait}. Call it when the task's own code has returned. A task that
     * answers inside its own code (a change on the world's thread) needs no such bound.
     */
    public void answerWithin(Duration wait, T failure) {
        done.completeOnTimeout(failure, wait.toMillis(), TimeUnit.MILLISECONDS);
    }

    public CompletableFuture<T> future() {
        return done;
    }

    /** The task calls this first and returns at once if it is false: the answer was already given. */
    public boolean start() {
        return claimed.compareAndSet(false, true);
    }

    /** What the task that started answers. */
    public void finish(T value) {
        done.complete(value);
    }

    /** The task could not be handed to the world, or its time is up: answers {@code failure} unless it started. */
    public void giveUp(T failure) {
        if (start()) {
            done.complete(failure);
        }
    }

    /** A closing world dropped the task: as {@link #giveUp}, but what waits does not run on that world's thread. */
    public void dropped(T failure) {
        if (start()) {
            done.completeAsync(() -> failure);
        }
    }
}
