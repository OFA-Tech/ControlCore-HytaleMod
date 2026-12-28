package net.ofatech.controlcore.api;

import java.util.Optional;
import java.util.concurrent.CompletionStage;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.avatar.Avatar;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;

/**
 * Pictures of players. They come from hyvatar.io, which gets the player's name; they show the skin, not worn armour.
 *
 * @since API 2.27.0
 */
public interface AvatarApi {

    /**
     * Fetches a picture and sends it to one viewer's game. Empty when pictures are switched off
     * ({@code controlcore:player-heads}), the viewer is not online, the player is not known, the picture cannot be had,
     * or the viewer has no free place: draw an initial then. A viewer holds at most 8 pictures; {@link Avatar#close()}
     * each when it is no longer shown.
     *
     * <p>The stage may complete on another thread, so return to the world's thread before touching a page.
     */
    CompletionStage<Optional<Avatar>> show(PlayerId viewer, AvatarRequest request);

    /** Limits the handle to pictures sent to this player, unless the player is an admin. */
    AvatarApi actingFor(PlayerId player);
}
