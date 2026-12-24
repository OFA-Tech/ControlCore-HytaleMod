package net.ofatech.controlcore.domain.ports.mods;

import java.util.List;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.result.Result;

public interface ModCatalog {

    List<ModInfo> mods();

    Result<ModInfo> setEnabled(String modId, boolean enabled);

    List<ConfigFile> configFiles(String modId);

    /** Whether a version is in a range written as in a manifest; an unknown (blank) version fits. Throws on a bad range. */
    boolean fits(String version, String range);

    record ConfigFile(String name, List<String> lines) {
        public ConfigFile {
            lines = List.copyOf(lines);
        }
    }
}
