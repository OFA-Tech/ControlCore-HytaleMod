package net.ofatech.controlcore.domain.ports.game;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

/** The world each online player was last seen entering. Reading it asks the game nothing. */
public interface PlayerWorlds {

    Optional<String> of(PlayerId player);

    void entered(PlayerId player, String world);

    /** A world read from the game, which never replaces one an entry event has told. */
    void found(PlayerId player, String world);

    void left(PlayerId player);
}
