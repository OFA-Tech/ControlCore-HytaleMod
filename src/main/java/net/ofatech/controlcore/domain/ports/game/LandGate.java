package net.ofatech.controlcore.domain.ports.game;

import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;

/** Asks before the game changes or uses blocks. */
public interface LandGate {

    interface Rules {

        /** {@code player} is empty for an explosion nobody caused. */
        boolean mayChange(Optional<PlayerId> player, Set<ChunkSpot> spots);

        boolean mayUse(PlayerId player, ChunkSpot spot);
    }

    void listen(Rules rules);
}
