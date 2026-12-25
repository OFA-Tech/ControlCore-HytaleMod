package net.ofatech.controlcore.infrastructure.platforms.hytale.mods;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The loaded plugins as last read. Asking never takes the plugin manager's lock: a world thread holds the asset lock,
 * and unloading a plugin takes the manager's lock and then that one, so the two would wait for each other for ever.
 */
final class PluginSnapshot<P> {

    private final Supplier<Map<String, P>> read;
    // Guarded by this, which is only ever held to copy or swap, so a world thread may wait for it.
    private final Map<String, P> added = new HashMap<>();
    private Map<String, P> last = Map.of();

    PluginSnapshot(Supplier<Map<String, P>> read) {
        this.read = read;
    }

    /** Takes the manager's lock, so never on a world thread. */
    void renew() {
        Map<String, P> before;
        synchronized (this) {
            before = new HashMap<>(added);
        }
        Map<String, P> fresh = new LinkedHashMap<>(read.get());
        synchronized (this) {
            // The reading settles all of these, also one whose start failed and is not in it.
            before.forEach(added::remove);
            last = fresh;
        }
    }

    /** A plugin that is being set up, known before the next reading. */
    synchronized void add(String id, P plugin) {
        added.put(id, plugin);
    }

    synchronized Map<String, P> get() {
        Map<String, P> all = new LinkedHashMap<>(last);
        all.putAll(added);
        return all;
    }
}
