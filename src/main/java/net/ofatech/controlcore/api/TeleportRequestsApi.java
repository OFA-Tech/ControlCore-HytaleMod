package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Teleport requests: one player asks to go to another, or asks the other to come. Every check the commands make is
 * made here too, so a mod cannot use this to get around ignore, claims or the settings. Nobody is moved between
 * worlds, and nothing is kept over a restart.
 *
 * <p>A mod with its own travel rules must register a {@link #guard}. Events: {@code TeleportRequestMade},
 * {@code TeleportRequestAccepted} and {@code TeleportRequestEnded}.
 */
public interface TeleportRequestsApi {

    /** {@code here} asks {@code to} to come to {@code from}; otherwise {@code from} asks to go to {@code to}. */
    record Request(PlayerId from, PlayerId to, boolean here, boolean accepted) {}

    /** The same, limited to what {@code player} may do as themselves. */
    TeleportRequestsApi actingFor(PlayerId player);

    /** A request the receiver ignores succeeds like any other and is never seen by them. */
    Result<Void> ask(PlayerId from, PlayerId to, boolean here);

    /**
     * Success means the request is being checked. Where somebody stands is read on the game's thread, so a refusal for
     * the place reaches both players as a message.
     */
    Result<Void> accept(PlayerId player, PlayerId from);

    Result<Void> deny(PlayerId player, PlayerId from);

    /** Takes back the player's own request. */
    Result<Void> cancel(PlayerId player);

    /** What this player sent and what they can answer. */
    List<Request> open(PlayerId player);

    Subscription guard(String modId, TeleportGuard guard);
}
