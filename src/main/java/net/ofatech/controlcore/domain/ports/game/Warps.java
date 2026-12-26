package net.ofatech.controlcore.domain.ports.game;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;

/** The warps of Hytale's Teleport plugin. Nothing is kept here. */
public interface Warps {

    /**
     * A warp as Hytale holds it, with every field its warps file keeps.
     *
     * @param pitch the facing; NaN where Hytale keeps none
     * @param created when it was made, as an ISO-8601 instant; null where Hytale keeps none
     */
    record Warp(
            String id,
            String world,
            double x,
            double y,
            double z,
            float pitch,
            float yaw,
            float roll,
            String creator,
            String created,
            int version) {

        /** The six fields History showed before it kept the whole warp. */
        public Warp(String id, String world, double x, double y, double z, String creator) {
            this(id, world, x, y, z, Float.NaN, Float.NaN, Float.NaN, creator, null, 1);
        }

        /** Where it is, as History and the screen show it. */
        public String where() {
            return world + " " + Math.round(x) + ", " + Math.round(y) + ", " + Math.round(z);
        }

        /** Whether this is the same warp as {@code other}; the version is left out, as Hytale does, since it changes. */
        public boolean same(Warp other) {
            return other != null
                    && Objects.equals(id, other.id)
                    && Objects.equals(world, other.world)
                    && Double.compare(x, other.x) == 0
                    && Double.compare(y, other.y) == 0
                    && Double.compare(z, other.z) == 0
                    && Float.compare(pitch, other.pitch) == 0
                    && Float.compare(yaw, other.yaw) == 0
                    && Float.compare(roll, other.roll) == 0
                    && Objects.equals(creator, other.creator)
                    && Objects.equals(created, other.created);
        }

        private static final String TAG = "W1";

        /** What History keeps: every field, language-free, so a later undo can put the warp back as it was. */
        public String stored() {
            return String.join(
                    "|",
                    TAG,
                    text(id),
                    text(world),
                    Double.toString(x),
                    Double.toString(y),
                    Double.toString(z),
                    Float.toString(pitch),
                    Float.toString(yaw),
                    Float.toString(roll),
                    text(creator),
                    text(created),
                    Integer.toString(version));
        }

        /** A warp from {@link #stored}; empty for text from before History kept the whole warp, or damaged text. */
        public static Optional<Warp> parse(String stored) {
            if (stored == null || !stored.startsWith(TAG + "|")) {
                return Optional.empty();
            }
            String[] part = stored.split("\\|", -1);
            if (part.length != 12) {
                return Optional.empty();
            }
            try {
                String created = untext(part[10]);
                if (created != null) {
                    Instant.parse(created);
                }
                return Optional.of(new Warp(
                        untext(part[1]),
                        untext(part[2]),
                        Double.parseDouble(part[3]),
                        Double.parseDouble(part[4]),
                        Double.parseDouble(part[5]),
                        Float.parseFloat(part[6]),
                        Float.parseFloat(part[7]),
                        Float.parseFloat(part[8]),
                        untext(part[9]),
                        created,
                        Integer.parseInt(part[11])));
            } catch (RuntimeException e) {
                return Optional.empty();
            }
        }

        /** {@code ~} for none, so that none and empty differ. */
        private static String text(String value) {
            return value == null ? "~" : "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
        }

        private static String untext(String value) {
            if (value.equals("~")) {
                return null;
            }
            if (!value.startsWith("=")) {
                throw new IllegalArgumentException(value);
            }
            return URLDecoder.decode(value.substring(1), StandardCharsets.UTF_8);
        }
    }

    /**
     * Another mod that protects a warp, or a question that failed.
     *
     * @param reason what that mod said, if anything
     */
    record Veto(Optional<String> reason) {}

    /**
     * @param done false if a warp of that name was there and {@code replace} was not set
     * @param replaced the warp that was overwritten
     */
    record Kept(boolean done, Optional<Warp> replaced) {}

    /** A warp made at a player's feet that is not kept yet. */
    interface Placed {

        Warp warp();

        /** Keeps it; Hytale saves its file on its own thread. */
        Kept keep(boolean replace);
    }

    /** False when the plugin is off or has not loaded the warps yet. */
    boolean available();

    List<Warp> all();

    /**
     * Fires Hytale's replace or remove event, as Hytale's command does and the plain calls do not. Hytale logs a
     * listener that throws and goes on, so only a cancel, or a failure to ask at all, is a veto.
     *
     * @return empty if nobody objects
     */
    Optional<Veto> veto(Warp warp, boolean remove);

    /** Reads the player's place on the world's thread; the answer is empty if the player is gone. */
    CompletableFuture<Optional<Placed>> placeAt(PlayerId player, String id, String creator);

    /** @return the warp that was removed; empty if there was none */
    Optional<Warp> remove(String id);

    /** Whether a world of that name is loaded: a warp is not put back into one that is not. */
    boolean hasWorld(String world);

    /** How an undo of a warp ended. */
    enum Restored {
        DONE,
        /** The warp is no longer what the caller saw: somebody changed it in between. */
        CHANGED,
        FAILED
    }

    /**
     * Puts a warp back as it was, only if the warp now held is still {@code expectedNow} (none if empty). One that
     * must not be there is taken away, one that must be there is put in whole, as Hytale keeps it. Does not ask
     * the other mods; the caller does that first.
     *
     * @param old what the warp must be afterwards; empty to remove it
     */
    Restored restore(Optional<Warp> expectedNow, Optional<Warp> old);

    /**
     * Moves the player on the world's thread. {@code claim} is asked there, right before the move and after everything
     * else that can refuse it; when it answers false nothing moves and the answer is false.
     */
    CompletableFuture<Boolean> go(PlayerId player, String id, java.util.function.BooleanSupplier claim);
}
