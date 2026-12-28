package net.ofatech.controlcore.domain.ports.game;

import java.util.function.BiPredicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.keys.KeySignal;

public interface EmptyHandInput {

    void reportAllKeys(boolean on);

    /** Which keys of which player charge while held; every other reported key ends at once. */
    void chargeWhen(BiPredicate<PlayerId, KeySignal> charges);
}
