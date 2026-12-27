package net.ofatech.controlcore.domain.ports.game;

import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.keys.KeySignal;

public interface PlayerInput {

    void listen(Listener listener);

    void stop();

    default void forget(PlayerId player) {}

    interface Listener {

        boolean pressed(PlayerId player, KeySignal signal);

        void held(PlayerId player, Set<KeySignal> held);

        /**
         * A key the listener previously pressed for this player has been let go. {@code cancelled} is true when
         * the client cancelled the hold (charge value -2); false when it released normally. Default does nothing,
         * so existing listeners keep working without change.
         *
         * @since API 2.26.0
         */
        default void released(PlayerId player, KeySignal signal, boolean cancelled) {}
    }
}
