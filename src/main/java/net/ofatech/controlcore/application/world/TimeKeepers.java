package net.ofatech.controlcore.application.world;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.model.text.Names;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;

/**
 * Which mods say they keep the time of which world. Nothing is stored: a mod declares again when it starts. Hytale
 * announces no unload, so a declaration counts only while its mod runs, which is looked at on each question, as
 * History does for a mod's undo.
 */
public final class TimeKeepers {

    /** One declaration; a new one each time, so closing an older handle cannot remove a newer one. */
    private record Declaration(String modId) {}

    private final ModCatalog mods;
    private final Map<String, Map<String, Declaration>> declared = new ConcurrentHashMap<>();

    public TimeKeepers(ModCatalog mods) {
        this.mods = mods;
    }

    public Subscription keep(String modId, String world) {
        Guard.notBlank(modId, "modId");
        Guard.notBlank(world, "world");
        String mod = modId.strip().toLowerCase(Locale.ROOT);
        String where = key(world);
        Declaration own = new Declaration(modId.strip());
        declared.computeIfAbsent(where, name -> new ConcurrentHashMap<>()).put(mod, own);
        return () -> declared.computeIfPresent(where, (name, byMod) -> {
            byMod.remove(mod, own);
            return byMod.isEmpty() ? null : byMod;
        });
    }

    /** The running mods that keep this world's time, each as {@code name (id)}, in the order of their ids. */
    List<String> of(String world) {
        Map<String, Declaration> byMod = declared.get(key(world));
        if (byMod == null || byMod.isEmpty()) {
            return List.of();
        }
        List<ModInfo> running = mods.mods().stream().filter(ModInfo::running).toList();
        return byMod.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .flatMap(entry ->
                        running.stream().filter(mod -> mod.id().equalsIgnoreCase(entry.getKey())).findFirst().stream())
                .map(TimeKeepers::shown)
                .toList();
    }

    /** The id always beside the name, since a name can be made to look like anybody's. */
    private static String shown(ModInfo mod) {
        String name = mod.name().strip();
        return name.isEmpty() || name.equals(mod.id()) || !Names.plain(name) ? mod.id() : name + " (" + mod.id() + ")";
    }

    private static String key(String world) {
        return world.strip().toLowerCase(Locale.ROOT);
    }
}
