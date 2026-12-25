package net.ofatech.controlcore.domain.ports.system;

import java.time.Instant;

@FunctionalInterface
public interface Clock {

    Instant now();

    /** For measuring how long ago something was: a wall clock that is set back does not move it. */
    default long nanos() {
        return System.nanoTime();
    }
}
