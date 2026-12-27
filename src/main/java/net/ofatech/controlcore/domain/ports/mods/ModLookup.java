package net.ofatech.controlcore.domain.ports.mods;

import java.util.Optional;

public interface ModLookup {

    boolean isLoaded(String modId);

    Optional<ClassLoader> classLoader(String modId);

    /** Registers cleanup on the loaded mod, or returns false if its identity is missing or ambiguous. */
    boolean onStop(String modId, Runnable cleanup);
}
