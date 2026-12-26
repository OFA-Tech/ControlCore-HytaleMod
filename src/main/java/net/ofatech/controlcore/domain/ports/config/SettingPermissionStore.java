package net.ofatech.controlcore.domain.ports.config;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;

public interface SettingPermissionStore {

    Map<String, SettingPermission> all();

    boolean put(String target, SettingPermission rule);

    /** Whether the saved rules could not be read at all, so none of them is known. */
    default boolean unreadable() {
        return false;
    }

    /**
     * The newest copy that ControlCore 0.22.2 or older moved aside, when the file is missing and that is why the rules
     * cannot be read. Never changed, moved or deleted by ControlCore.
     */
    default Optional<Path> movedAside() {
        return Optional.empty();
    }

    /** The save versions, when the file was made by a newer ControlCore and is left as it is. Counts as unreadable. */
    default Optional<OwnFiles.Newer> madeByNewer() {
        return Optional.empty();
    }

    /** Whether the folder could not be listed for such copies, which counts as the file being damaged. */
    default boolean folderUnlisted() {
        return false;
    }
}
