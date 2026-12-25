package net.ofatech.controlcore.infrastructure.platforms.hytale.config;

import com.hypixel.hytale.server.core.util.Config;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.ModSettings;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.config.SettingsProvider;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class HytaleSettingsProvider implements SettingsProvider {

    private final ModSettings settings;

    public HytaleSettingsProvider(Path dataDirectory, Log log) {
        this.settings = load(
                new Config<>(dataDirectory, "Settings", ControlCoreConfig.CODEC),
                Files.exists(dataDirectory.resolve("Settings.json")),
                log);
    }

    /** The keys of Settings.json, taken from the codec that reads it. Every one of them is on or off. */
    public static Map<String, SettingType<?>> keys() {
        return ControlCoreConfig.CODEC.getEntries().keySet().stream()
                .collect(Collectors.toMap(Function.identity(), key -> SettingType.bool()));
    }

    @Override
    public ModSettings current() {
        return settings;
    }

    private static ModSettings load(Config<ControlCoreConfig> config, boolean exists, Log log) {
        try {
            config.load().join();
            // The codec writes only the keys it knows, so a file that exists is never written.
            if (!exists) {
                config.save().join();
            }
            return config.get().toSettings();
        } catch (RuntimeException e) {
            log.error("Could not load Settings.json; using defaults", e);
            return ModSettings.DEFAULTS;
        }
    }
}
