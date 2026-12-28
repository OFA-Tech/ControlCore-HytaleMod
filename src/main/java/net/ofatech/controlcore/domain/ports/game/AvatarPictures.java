package net.ofatech.controlcore.domain.ports.game;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;

public interface AvatarPictures {

    /** Fetches a PNG from the picture website. Blocks; empty when it could not be had. */
    Optional<byte[]> download(String name, AvatarRequest.Shot shot, int degrees, int pixels);

    /** Sends a picture to the viewer's game under a path relative to {@code Common/UI/Custom}. */
    void send(PlayerId viewer, String texturePath, byte[] png);
}
