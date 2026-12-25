package net.ofatech.controlcore.domain.ports.game;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;

/** The warps of Hytale's Teleport plugin. Nothing is kept here. */
public interface Warps {

    /** A warp as Hytale holds it. */
    record Warp(String id, String world, double x, double y, double z, String creator) {

        /** Where it is, as History and the screen show it. */
        public String where() {
            return world + " " + Math.round(x) + ", " + Math.round(y) + ", " + Math.round(z);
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

    /** Moves the player on the world's thread. */
    CompletableFuture<Boolean> go(PlayerId player, String id);
}
