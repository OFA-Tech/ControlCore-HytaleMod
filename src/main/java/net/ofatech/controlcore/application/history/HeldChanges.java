package net.ofatech.controlcore.application.history;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Lets a service make a change inside its lock, which keeps History in order, while other mods hear of it only after
 * this thread has left the lock. Otherwise a listener that waits for another thread could stop both for good. The same
 * goes for anything else that runs another mod's code, such as a rule's action.
 */
public final class HeldChanges {

    private static final ThreadLocal<List<Runnable>> HELD = new ThreadLocal<>();

    private HeldChanges() {}

    /** Call it before taking the lock. Inside another call the outer one sends the events. */
    public static <T> T during(Supplier<T> work) {
        if (HELD.get() != null) {
            return work.get();
        }
        List<Runnable> held = new ArrayList<>();
        HELD.set(held);
        try {
            return work.get();
        } finally {
            HELD.remove();
            held.forEach(Runnable::run);
        }
    }

    public static void during(Runnable work) {
        during(() -> {
            work.run();
            return null;
        });
    }

    /** A held event still carries whoever made the change. */
    public static void send(Runnable event) {
        List<Runnable> held = HELD.get();
        if (held == null) {
            event.run();
        } else {
            ChangeContext.Attribution by = ChangeContext.current();
            held.add(() -> ChangeContext.as(by, () -> {
                event.run();
                return null;
            }));
        }
    }
}
