package net.ofatech.controlcore.domain.ports.game;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.ports.game.Warps.Restored;
import net.ofatech.controlcore.domain.ports.system.Log;

/**
 * The steps of putting a warp back, kept apart from Hytale's classes so they can be tried with a table that fails.
 * Everything that can fail is prepared first and the table is changed last, so the server is never left with neither
 * the old warp nor the one it had.
 */
public final class WarpSwap {

    private WarpSwap() {}

    /** What a swap works on: Hytale's warp table, with {@code H} as the warp objects Hytale holds. */
    public interface Table<H> {

        Optional<H> held(String id);

        Warps.Warp shown(H held);

        /** Builds a warp Hytale can hold; may throw, for instance if its world is gone. */
        H build(Warps.Warp warp);

        /** Removes the warp only while it is still that very one. */
        boolean removeIfSame(H held);

        /** Adds the warp only where none is; may throw. */
        boolean addIfAbsent(H made);
    }

    public static <H> Restored swap(
            Table<H> table, Optional<Warps.Warp> expectedNow, Optional<Warps.Warp> old, Log log) {
        String id = expectedNow.or(() -> old).orElseThrow().id();
        Optional<H> held;
        H made = null;
        try {
            held = table.held(id);
            if (held.isPresent() != expectedNow.isPresent()
                    || held.isPresent() && !expectedNow.get().same(table.shown(held.get()))) {
                return Restored.CHANGED;
            }
            if (old.isPresent()) {
                made = table.build(old.get());
            }
        } catch (RuntimeException e) {
            Failures.throwIfFatal(e);
            log.error("Could not put the warp " + id + " back; nothing was changed", e);
            return Restored.FAILED;
        }
        try {
            if (held.isPresent() && !table.removeIfSame(held.get())) {
                return Restored.CHANGED;
            }
            if (made == null || table.addIfAbsent(made)) {
                return Restored.DONE;
            }
            // Somebody set a warp under the name after ours was taken away: theirs stays, ours is logged.
            if (held.isPresent()) {
                log.warn("The warp " + id + " was taken away to put an older one back, but another warp was set "
                        + "meanwhile and stays. The one taken away, to set again by hand: "
                        + table.shown(held.get()).stored());
            }
            return Restored.CHANGED;
        } catch (RuntimeException e) {
            Failures.throwIfFatal(e);
            log.error("Could not put the warp " + id + " back", e);
            Optional<H> now = table.held(id);
            if (made != null && now.isPresent() && now.get() == made) {
                log.warn("The older warp " + id
                        + " is in, but Hytale failed after putting it in; its file may not be saved yet.");
                return Restored.DONE;
            }
            if (held.isPresent() && now.isEmpty()) {
                putBack(table, held.get(), id, log);
            }
            return Restored.FAILED;
        }
    }

    /** Not over a warp somebody set meanwhile. If even this fails, the log holds the whole warp for an admin. */
    private static <H> void putBack(Table<H> table, H held, String id, Log log) {
        String whole = table.shown(held).stored();
        try {
            if (!table.addIfAbsent(held)) {
                log.warn("Another warp was set as " + id
                        + " meanwhile and stays. The one taken away, to set again by hand: " + whole);
            }
        } catch (RuntimeException e) {
            Failures.throwIfFatal(e);
            log.error("Could not put the warp " + id + " back. To set it again by hand: " + whole, e);
        }
    }
}
