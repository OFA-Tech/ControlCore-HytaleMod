package net.ofatech.controlcore.domain.ports.game;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;

/** The spawn of each world as Hytale keeps it in the world's config. Nothing is kept here. */
public interface Spawns {

    /**
     * A world's spawn.
     *
     * @param points how many spawn points its provider has; the position is the first one, NaN where Hytale has not
     *     worked it out yet
     */
    record Spawn(String world, int points, double x, double y, double z) {

        /** Where it is, as History and the screen show it. */
        public String where() {
            String at = shown(x) + ", " + shown(y) + ", " + shown(z);
            return points > 1 ? at + " (" + points + " points)" : at;
        }

        private static String shown(double value) {
            return Double.isNaN(value) ? "?" : Long.toString(Math.round(value));
        }
    }

    /**
     * What a change did.
     *
     * @param after the spawn now; the world's default after a reset, which Hytale may not have worked out yet
     * @param beforeProvider the provider the world's config itself held before, as language-free text; empty if it held
     *     none and the default was used
     * @param afterProvider the same, after
     */
    record Changed(Spawn before, Spawn after, String beforeProvider, String afterProvider) {

        /** What History keeps of the state before: enough for an undo to put the whole provider back. */
        public String storedBefore() {
            return new Whole(before.where(), beforeProvider).stored();
        }

        /** What History keeps of the state after. */
        public String storedAfter() {
            return new Whole(after.where(), afterProvider).stored();
        }
    }

    /**
     * A world's spawn as History keeps it.
     *
     * @param where the first point, for showing
     * @param provider what the config itself held, as Hytale writes it into the world's config; empty if nothing and
     *     the default was used
     */
    record Whole(String where, String provider) {

        private static final String TAG = "S1";

        public String stored() {
            return String.join(
                    "|",
                    TAG,
                    URLEncoder.encode(where, StandardCharsets.UTF_8),
                    provider.isEmpty() ? "~" : "=" + URLEncoder.encode(provider, StandardCharsets.UTF_8));
        }

        /** Empty for text from before History kept the whole provider, or damaged text. */
        public static Optional<Whole> parse(String stored) {
            if (stored == null || !stored.startsWith(TAG + "|")) {
                return Optional.empty();
            }
            String[] part = stored.split("\\|", -1);
            if (part.length != 3 || !(part[2].equals("~") || part[2].startsWith("=") && part[2].length() > 1)) {
                return Optional.empty();
            }
            try {
                return Optional.of(new Whole(
                        URLDecoder.decode(part[1], StandardCharsets.UTF_8),
                        part[2].equals("~") ? "" : URLDecoder.decode(part[2].substring(1), StandardCharsets.UTF_8)));
            } catch (RuntimeException e) {
                return Optional.empty();
            }
        }
    }

    /** How an undo of a spawn ended. */
    enum Restored {
        DONE,
        /** The world's own spawn is no longer what the caller saw: somebody changed it in between. */
        CHANGED,
        WORLD_GONE,
        /** Nothing was changed: the provider could not be read back, or Hytale failed. */
        FAILED
    }

    /**
     * Puts a world's own spawn provider back, on the world's thread, only if what the config holds now is still
     * {@code expectedNow}, and tells Hytale the config changed. The old provider is read back before anything is
     * touched, so one that cannot be read changes nothing.
     *
     * @param expectedNow the provider text the config must hold now; empty for none (the default is in use)
     * @param old the provider text to put back; empty to clear it so the default is used
     */
    CompletableFuture<Restored> restore(String world, String expectedNow, String old);

    /** False when Hytale's Teleport plugin, which owns {@code /spawn}, is off. */
    boolean available();

    /** The names of the loaded worlds. */
    List<String> worlds();

    /** @return empty if there is no such world */
    Optional<Spawn> read(String world);

    /**
     * Moves the player to the spawn of {@code world}, as Hytale's {@code /spawn} does, on the player's world thread,
     * and keeps the place the player left for {@code /back}.
     *
     * @param claim asked on that thread right before the move and after everything else that can refuse it; when it
     *     answers false nothing moves
     * @return false if the player is gone, the world is gone, the spawn cannot be worked out or {@code claim} said no
     */
    CompletableFuture<Boolean> go(PlayerId player, String world, java.util.function.BooleanSupplier claim);

    /**
     * Makes the place where the player stands, with the player's facing, the spawn of the player's world, on that
     * world's thread, and tells Hytale the config changed. Whatever provider the world had is replaced.
     *
     * @return empty if the player is gone
     */
    CompletableFuture<Optional<Changed>> setAt(PlayerId player);

    /**
     * Clears the world's own spawn so its default is used, on that world's thread, and tells Hytale the config
     * changed, which Hytale's own command does not.
     *
     * @return empty if there is no such world
     */
    CompletableFuture<Optional<Changed>> reset(String world);
}
