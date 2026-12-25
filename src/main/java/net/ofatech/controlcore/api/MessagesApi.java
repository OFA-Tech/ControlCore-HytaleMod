package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Private messages and ignore lists. There are no events, and nothing to read a message back with. A mod that shows
 * anything here to players must use {@link #actingFor}: without it a mod can write in a player's name and read ignore
 * lists, which are never to be shown to others.
 *
 * @since API 2.11.0
 */
public interface MessagesApi {

    /** This API as that player: every call may only be about themselves. */
    MessagesApi actingFor(PlayerId player);

    /**
     * Sends a private message, obeying mute, ignore, length and rate. Success does not say that it arrived: a sender
     * who is ignored is not told.
     */
    Result<Void> send(PlayerId from, PlayerId to, String text);

    Result<Void> ignore(PlayerId player, PlayerId other);

    Result<Void> unignore(PlayerId player, PlayerId other);

    /** Empty when acting for somebody else. */
    List<PlayerId> ignored(PlayerId player);
}
