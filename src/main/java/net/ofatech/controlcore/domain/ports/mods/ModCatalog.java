package net.ofatech.controlcore.domain.ports.mods;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.result.Result;

public interface ModCatalog {

    List<ModInfo> mods();

    Result<ModInfo> setEnabled(String modId, boolean enabled);

    List<ConfigFile> configFiles(String modId);

    /** Whether a version is in a range written as in a manifest; an unknown (blank) version fits. Throws on a bad range. */
    boolean fits(String version, String range);

    /**
     * The present run of a mod that has fully started, whatever the case of its id; empty if it is not running. A mod that was
     * reloaded gives another object, so compare with {@code ==}.
     */
    Optional<Object> running(String modId);

    /** The running mod's id as it writes it itself, whatever spelling it was asked by. */
    Optional<String> runningId(String modId);

    record ConfigFile(String name, List<String> lines) {
        public ConfigFile {
            lines = List.copyOf(lines);
        }
    }
}
