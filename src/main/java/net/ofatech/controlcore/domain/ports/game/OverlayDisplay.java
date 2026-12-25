package net.ofatech.controlcore.domain.ports.game;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hud.Overlay;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;
import net.ofatech.controlcore.domain.model.hud.TrackedBox;

public interface OverlayDisplay {

    void render(PlayerId player, Overlay overlay);

    void hytaleToast(PlayerId player, String title, String text, ToastLevel level);

    /** Draws the tracked goal's box, or takes it away when empty. */
    void tracked(PlayerId player, Optional<TrackedBox> box);
}
