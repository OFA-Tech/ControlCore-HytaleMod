package net.ofatech.controlcore.fakes;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.ports.mods.ModLookup;

public final class FakeModLookup implements ModLookup {

    public final Set<String> loaded = ConcurrentHashMap.newKeySet();
    private final Map<String, List<Runnable>> cleanup = new ConcurrentHashMap<>();

    @Override
    public boolean isLoaded(String modId) {
        return loaded.contains(modId);
    }

    @Override
    public Optional<ClassLoader> classLoader(String modId) {
        return loaded.contains(modId) ? Optional.of(FakeModLookup.class.getClassLoader()) : Optional.empty();
    }

    @Override
    public boolean onStop(String modId, Runnable work) {
        if (!loaded.contains(modId)) {
            return false;
        }
        cleanup.computeIfAbsent(modId, key -> new java.util.ArrayList<>()).add(work);
        return true;
    }

    public void stop(String modId) {
        loaded.remove(modId);
        cleanup.getOrDefault(modId, List.of()).forEach(Runnable::run);
        cleanup.remove(modId);
    }
}
