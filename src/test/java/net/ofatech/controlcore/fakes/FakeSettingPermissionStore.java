package net.ofatech.controlcore.fakes;

import java.util.Map;
import java.util.TreeMap;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.ports.config.SettingPermissionStore;

public final class FakeSettingPermissionStore implements SettingPermissionStore {

    public final Map<String, SettingPermission> rules = new TreeMap<>();
    public boolean failWrites;
    public boolean unreadable;
    public java.nio.file.Path movedAside;
    public boolean folderUnlisted;
    public java.util.Optional<net.ofatech.controlcore.domain.ports.config.OwnFiles.Newer> newer =
            java.util.Optional.empty();

    @Override
    public boolean unreadable() {
        return unreadable || movedAside != null || folderUnlisted || newer.isPresent();
    }

    @Override
    public java.util.Optional<net.ofatech.controlcore.domain.ports.config.OwnFiles.Newer> madeByNewer() {
        return newer;
    }

    @Override
    public java.util.Optional<java.nio.file.Path> movedAside() {
        return java.util.Optional.ofNullable(movedAside);
    }

    @Override
    public boolean folderUnlisted() {
        return folderUnlisted;
    }

    @Override
    public synchronized Map<String, SettingPermission> all() {
        return Map.copyOf(rules);
    }

    @Override
    public synchronized boolean put(String target, SettingPermission rule) {
        if (failWrites || unreadable()) {
            return false;
        }
        if (rule.isInherit()) {
            rules.remove(target);
        } else {
            rules.put(target, rule);
        }
        return true;
    }
}
