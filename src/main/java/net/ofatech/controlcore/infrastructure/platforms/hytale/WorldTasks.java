package net.ofatech.controlcore.infrastructure.platforms.hytale;

import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicBoolean;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.ports.system.Log;

/** A world that is closing takes no more tasks and throws, which must not end a loop over players or worlds. */
public final class WorldTasks {

    private WorldTasks() {}

    public static boolean run(Executor world, Runnable task) {
        try {
            world.execute(task);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * For a task somebody waits for: a closing world also drops tasks it had taken, and then calls {@code dropped} on
     * its own thread while it shuts down, so that must be short and must not wait.
     */
    public static boolean run(Executor world, Runnable task, Runnable dropped, Log log) {
        // A world can be closed while the task runs: then it did run, and only that is true.
        AtomicBoolean settled = new AtomicBoolean();
        Runnable once = () -> {
            if (settled.compareAndSet(false, true)) {
                task.run();
            }
        };
        return run(world, new FutureTask<Void>(once, null) {

            @Override
            protected void done() {
                if (isCancelled() && settled.compareAndSet(false, true)) {
                    try {
                        dropped.run();
                    } catch (Throwable e) {
                        // Thrown on, it would end the loop that cancels the rest of the closing world's tasks.
                        log.error("Could not tell that a closing world dropped a task", e);
                        Failures.throwIfFatal(e);
                    }
                }
            }

            @Override
            protected void setException(Throwable failure) {
                super.setException(failure);
                // A FutureTask would keep it to itself; the world has to log it as for any task.
                if (failure instanceof Error error) {
                    throw error;
                }
                if (failure instanceof RuntimeException exception) {
                    throw exception;
                }
            }
        });
    }
}
