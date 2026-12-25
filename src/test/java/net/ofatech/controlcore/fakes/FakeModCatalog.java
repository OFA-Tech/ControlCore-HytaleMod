package net.ofatech.controlcore.fakes;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.ofatech.controlcore.domain.model.mods.ModDependency;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.infrastructure.platforms.hytale.mods.VersionRanges;

public final class FakeModCatalog implements ModCatalog {

    public final List<ModInfo> mods = new CopyOnWriteArrayList<>();
    public final Map<String, List<ConfigFile>> files = new ConcurrentHashMap<>();

    public ModInfo add(String id, boolean core, ModDependency... dependencies) {
        String[] parts = id.split(":", 2);
        ModInfo mod = new ModInfo(
                id,
                parts[1],
                parts[0],
                "1.0.0",
                "",
                List.of("Someone"),
                "",
                ModInfo.Kind.PLUGIN,
                ModInfo.State.ENABLED,
                core,
                true,
                Optional.empty(),
                List.of(dependencies),
                "",
                true);
        mods.add(mod);
        return mod;
    }

    public int listed;
    public RuntimeException listThrows;
    public java.lang.Error listError;

    @Override
    public List<ModInfo> mods() {
        listed++;
        if (listError != null) {
            throw listError;
        }
        if (listThrows != null) {
            throw listThrows;
        }
        return List.copyOf(mods);
    }

    @Override
    public Result<ModInfo> setEnabled(String modId, boolean enabled) {
        for (int index = 0; index < mods.size(); index++) {
            ModInfo mod = mods.get(index);
            if (mod.id().equals(modId)) {
                ModInfo changed = mod.withEnabledAfterRestart(enabled);
                mods.set(index, changed);
                return Result.success(changed);
            }
        }
        return Result.failure(Error.notFound("Mods.Unknown", "no " + modId));
    }

    @Override
    public boolean fits(String version, String range) {
        return VersionRanges.fits(version, range);
    }

    @Override
    public Optional<Object> running(String modId) {
        for (ModInfo mod : mods) {
            if (mod.id().equalsIgnoreCase(modId) && mod.running()) {
                return Optional.of(mod);
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<String> runningId(String modId) {
        return mods.stream()
                .filter(mod -> mod.id().equalsIgnoreCase(modId) && mod.running())
                .map(ModInfo::id)
                .findFirst();
    }

    @Override
    public List<ConfigFile> configFiles(String modId) {
        return files.getOrDefault(modId, List.of());
    }
}
