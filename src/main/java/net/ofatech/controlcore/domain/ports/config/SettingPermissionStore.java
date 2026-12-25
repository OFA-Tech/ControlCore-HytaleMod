package net.ofatech.controlcore.domain.ports.config;

import java.util.Map;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;

public interface SettingPermissionStore {

    Map<String, SettingPermission> all();

    boolean put(String target, SettingPermission rule);

    /** Whether the saved rules could not be read at all, so none of them is known. */
    default boolean unreadable() {
        return false;
    }
}
