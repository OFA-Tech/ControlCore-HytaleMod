package net.ofatech.controlcore.domain.ports.game;

import java.util.Collection;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;

public interface Players {

    Optional<PlayerInfo> find(PlayerId id);

    Optional<PlayerInfo> findByName(String name);

    Collection<PlayerInfo> online();

    /**
     * One object for each time a player is connected, the same one from joining until they are gone from
     * {@link #online()}. It is still found while the others are told that the player left.
     */
    Optional<Object> connection(PlayerId id);

    /** Whether the game hides {@code other} from {@code viewer}, as a vanish mod does. */
    default boolean hidden(PlayerId viewer, PlayerId other) {
        return false;
    }

    /**
     * Whether {@code other} must look offline to whoever is asking. Never for themselves, nor when no
     * player is asking (the console, the server, automation).
     */
    default boolean concealed(Optional<PlayerId> viewer, PlayerId other) {
        return viewer.filter(id -> !id.equals(other) && hidden(id, other)).isPresent();
    }

    default Optional<String> language(PlayerId id) {
        return Optional.empty();
    }
}
