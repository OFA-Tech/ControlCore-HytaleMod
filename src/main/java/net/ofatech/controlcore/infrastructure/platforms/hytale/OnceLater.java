package net.ofatech.controlcore.infrastructure.platforms.hytale;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/** Runs a delayed piece of work once however often it is asked for while it waits. */
public final class OnceLater {

    private final AtomicBoolean pending = new AtomicBoolean();

    public void request(Executor later, Runnable work) {
        if (!pending.compareAndSet(false, true)) {
            return;
        }
        boolean taken = false;
        try {
            later.execute(() -> {
                // Cleared first: the work may fail, or hand on to a world that drops it.
                pending.set(false);
                work.run();
            });
            taken = true;
        } finally {
            if (!taken) {
                pending.set(false);
            }
        }
    }
}
