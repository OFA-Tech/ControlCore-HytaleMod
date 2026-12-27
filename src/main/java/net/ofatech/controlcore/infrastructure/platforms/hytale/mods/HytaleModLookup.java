package net.ofatech.controlcore.infrastructure.platforms.hytale.mods;

import com.hypixel.hytale.common.plugin.PluginIdentifier;
import com.hypixel.hytale.server.core.plugin.PluginBase;
import com.hypixel.hytale.server.core.plugin.PluginManager;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.ports.mods.ModLookup;

public final class HytaleModLookup implements ModLookup {

    @Override
    public boolean isLoaded(String modId) {
        return plugin(modId).filter(plugin -> !plugin.getState().isInactive()).isPresent();
    }

    @Override
    public Optional<ClassLoader> classLoader(String modId) {
        return plugin(modId).map(plugin -> plugin.getClass().getClassLoader());
    }

    @Override
    public boolean onStop(String modId, Runnable cleanup) {
        List<PluginBase> matches = manager().getPlugins().stream()
                .filter(plugin -> !plugin.getState().isInactive())
                .filter(plugin -> plugin.getIdentifier().toString().equalsIgnoreCase(modId)
                        || plugin.getIdentifier().getName().equalsIgnoreCase(modId))
                .toList();
        if (matches.size() != 1) {
            return false;
        }
        CompletableFuture<Void> lifetime = new CompletableFuture<>();
        lifetime.whenComplete((ignored, failure) -> cleanup.run());
        matches.getFirst().getTaskRegistry().registerTask(lifetime);
        return true;
    }

    private static Optional<PluginBase> plugin(String modId) {
        PluginIdentifier id;
        try {
            id = PluginIdentifier.fromString(modId);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        return Optional.ofNullable(manager().getPlugin(id));
    }

    private static PluginManager manager() {
        return PluginManager.get();
    }
}
