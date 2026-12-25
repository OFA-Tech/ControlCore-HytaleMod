package net.ofatech.controlcore.infrastructure.platforms.hytale.mods;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.hypixel.hytale.assetstore.AssetPack;
import com.hypixel.hytale.common.plugin.AuthorInfo;
import com.hypixel.hytale.common.plugin.PluginIdentifier;
import com.hypixel.hytale.common.plugin.PluginManifest;
import com.hypixel.hytale.common.semver.Semver;
import com.hypixel.hytale.common.semver.SemverRange;
import com.hypixel.hytale.common.util.java.ManifestUtil;
import com.hypixel.hytale.event.EventRegistry;
import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.HytaleServerConfig;
import com.hypixel.hytale.server.core.asset.AssetModule;
import com.hypixel.hytale.server.core.asset.common.CommonAssetRegistry;
import com.hypixel.hytale.server.core.config.ModConfig;
import com.hypixel.hytale.server.core.plugin.PluginBase;
import com.hypixel.hytale.server.core.plugin.PluginManager;
import com.hypixel.hytale.server.core.plugin.PluginState;
import com.hypixel.hytale.server.core.plugin.event.PluginSetupEvent;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.mods.ModDependency;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.infrastructure.platforms.hytale.server.HytaleServerConfiguration;

public final class HytaleModCatalog implements ModCatalog {

    private static final int MAX_FILES = 5;
    private static final int MAX_LINES = 60;
    private static final long MAX_FILE_BYTES = 256 * 1024;

    private static final Duration RENEW_EVERY = Duration.ofSeconds(5);

    private final PluginSnapshot<PluginBase> snapshot = new PluginSnapshot<>(this::readPlugins);
    private volatile Map<String, PluginManifest> available = Map.of();
    private final HytaleServerConfiguration serverConfig;
    private final Log log;

    public HytaleModCatalog(
            HytaleServerConfiguration serverConfig, Log log, Scheduler scheduler, EventRegistry events) {
        this.serverConfig = serverConfig;
        this.log = log;
        // Fires before a plugin's start, so a mod that records there is already known.
        events.registerGlobal(PluginSetupEvent.class, event -> {
            PluginBase plugin = event.getPlugin();
            snapshot.add(plugin.getIdentifier().toString(), plugin);
        });
        snapshot.renew();
        scheduler.schedule(RENEW_EVERY, RENEW_EVERY, snapshot::renew);
    }

    private Map<String, PluginBase> readPlugins() {
        PluginManager plugins = PluginManager.get();
        Map<String, PluginManifest> manifests = new LinkedHashMap<>();
        plugins.getAvailablePlugins().forEach((id, manifest) -> manifests.put(id.toString(), manifest));
        available = manifests;
        Map<String, PluginBase> loaded = new LinkedHashMap<>();
        for (PluginBase plugin : plugins.getPlugins()) {
            loaded.put(plugin.getIdentifier().toString(), plugin);
        }
        return loaded;
    }

    @Override
    public List<ModInfo> mods() {
        Map<String, PluginBase> loaded = snapshot.get();
        Map<String, AssetPack> packs = new HashMap<>();
        for (AssetPack pack : AssetModule.get().getAssetPacks()) {
            packs.put(pack.getName(), pack);
        }
        Map<String, PluginManifest> manifests = new LinkedHashMap<>(available);
        loaded.forEach((id, plugin) -> manifests.putIfAbsent(id, plugin.getManifest()));

        HytaleServerConfig config = HytaleServer.get().getConfig();
        Map<String, PluginManifest> installed = new HashMap<>(manifests);
        packs.forEach((id, pack) -> {
            if (pack.getManifest() != null) {
                installed.putIfAbsent(id, pack.getManifest());
            }
        });
        List<ModInfo> mods = new ArrayList<>();
        manifests.forEach((id, manifest) -> {
            PluginBase plugin = loaded.get(id);
            ModInfo.Kind kind = packs.containsKey(id) ? ModInfo.Kind.PLUGIN_WITH_ASSETS : ModInfo.Kind.PLUGIN;
            mods.add(info(id, manifest, kind, state(plugin), config, installed));
        });
        packs.forEach((id, pack) -> {
            if (!manifests.containsKey(id) && pack.getManifest() != null) {
                mods.add(info(
                        id, pack.getManifest(), ModInfo.Kind.ASSET_PACK, ModInfo.State.ENABLED, config, installed));
            }
        });
        return mods;
    }

    @Override
    public Result<ModInfo> setEnabled(String modId, boolean enabled) {
        PluginIdentifier id;
        try {
            id = PluginIdentifier.fromString(modId);
        } catch (RuntimeException e) {
            return unknown(modId);
        }
        HytaleServerConfig config = HytaleServer.get().getConfig();
        Map<PluginIdentifier, ModConfig> modConfig = new HashMap<>(config.getModConfig());
        ModConfig entry = modConfig.computeIfAbsent(id, key -> new ModConfig());
        entry.setEnabled(enabled);
        config.setModConfig(modConfig);
        serverConfig.save(config);
        return mods().stream()
                .filter(mod -> mod.id().equals(id.toString()))
                .findFirst()
                .map(Result::success)
                .orElseGet(() -> unknown(modId));
    }

    @Override
    public List<ConfigFile> configFiles(String modId) {
        PluginBase plugin;
        try {
            plugin = snapshot.get().get(PluginIdentifier.fromString(modId).toString());
        } catch (RuntimeException e) {
            return List.of();
        }
        if (plugin == null || plugin.getDataDirectory() == null || !Files.isDirectory(plugin.getDataDirectory())) {
            return List.of();
        }
        List<ConfigFile> files = new ArrayList<>();
        try (Stream<Path> listing = Files.list(plugin.getDataDirectory())) {
            for (Path file : listing.filter(
                            path -> path.getFileName().toString().endsWith(".json"))
                    .filter(Files::isRegularFile)
                    .sorted()
                    .limit(MAX_FILES)
                    .toList()) {
                files.add(read(file));
            }
        } catch (IOException e) {
            log.warn("Could not list the config files of " + modId + ": " + e.getMessage());
        }
        return files;
    }

    @Override
    public boolean fits(String version, String range) {
        return VersionRanges.fits(version, range);
    }

    @Override
    public Optional<Object> running(String modId) {
        for (PluginBase plugin : snapshot.get().values()) {
            if (plugin.getIdentifier().toString().equalsIgnoreCase(modId)) {
                return plugin.getState() == PluginState.ENABLED ? Optional.of(plugin) : Optional.empty();
            }
        }
        for (AssetPack pack : AssetModule.get().getAssetPacks()) {
            if (pack.getName().equalsIgnoreCase(modId)) {
                return Optional.of(pack);
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<String> runningId(String modId) {
        for (PluginBase plugin : snapshot.get().values()) {
            String id = plugin.getIdentifier().toString();
            if (id.equalsIgnoreCase(modId)) {
                // A mod may record from its own start.
                boolean up = plugin.getState() == PluginState.ENABLED || plugin.getState() == PluginState.START;
                return up ? Optional.of(id) : Optional.empty();
            }
        }
        return AssetModule.get().getAssetPacks().stream()
                .map(AssetPack::getName)
                .filter(name -> name.equalsIgnoreCase(modId))
                .findFirst();
    }

    private ConfigFile read(Path file) {
        List<String> lines = new ArrayList<>();
        try {
            if (Files.size(file) > MAX_FILE_BYTES) {
                return new ConfigFile(file.getFileName().toString(), List.of("(too large to show)"));
            }
            try (Reader reader = Files.newBufferedReader(file)) {
                flatten("", JsonParser.parseReader(reader), lines);
            }
        } catch (IOException | RuntimeException e) {
            lines.add("(could not read: " + e.getMessage() + ")");
        }
        if (lines.size() > MAX_LINES) {
            int more = lines.size() - MAX_LINES;
            lines = new ArrayList<>(lines.subList(0, MAX_LINES));
            lines.add("... " + more + " more");
        }
        return new ConfigFile(file.getFileName().toString(), lines);
    }

    private static void flatten(String path, JsonElement element, List<String> lines) {
        if (element.isJsonObject()) {
            if (element.getAsJsonObject().isEmpty()) {
                lines.add((path.isEmpty() ? "(empty)" : path + " = {}"));
            }
            element.getAsJsonObject()
                    .entrySet()
                    .forEach(entry -> flatten(
                            path.isEmpty() ? entry.getKey() : path + "." + entry.getKey(), entry.getValue(), lines));
        } else if (element.isJsonArray()
                && element.getAsJsonArray().asList().stream().allMatch(JsonElement::isJsonPrimitive)) {
            lines.add(path + " = " + element);
        } else if (element.isJsonArray()) {
            for (int index = 0; index < element.getAsJsonArray().size(); index++) {
                flatten(path + "[" + index + "]", element.getAsJsonArray().get(index), lines);
            }
        } else {
            String value = element.isJsonNull()
                    ? "null"
                    : element.getAsJsonPrimitive().isString() ? element.getAsString() : element.toString();
            lines.add(path + " = " + (value.length() > 120 ? value.substring(0, 117) + "..." : value));
        }
    }

    private static ModInfo info(
            String id,
            PluginManifest manifest,
            ModInfo.Kind kind,
            ModInfo.State state,
            HytaleServerConfig config,
            Map<String, PluginManifest> installed) {
        String group = nullToEmpty(manifest.getGroup());
        String name = nullToEmpty(manifest.getName());
        boolean core = PluginManifest.CORE_GROUP.equalsIgnoreCase(group);
        List<String> authors = new ArrayList<>();
        if (manifest.getAuthors() != null) {
            for (AuthorInfo author : manifest.getAuthors()) {
                if (author != null
                        && author.getName() != null
                        && !author.getName().isBlank()) {
                    authors.add(author.getName());
                }
            }
        }
        String logoFile = group + "_" + name + ".png";
        Optional<String> logo =
                CommonAssetRegistry.hasCommonAsset("UI/Custom/" + logoFile) ? Optional.of(logoFile) : Optional.empty();
        return new ModInfo(
                id,
                name.isEmpty() ? id : name,
                group,
                manifest.getVersion() == null ? "" : manifest.getVersion().toString(),
                manifest.getDescription(),
                authors,
                manifest.getWebsite(),
                kind,
                state,
                core,
                core || enabledAfterRestart(id, manifest, config),
                logo,
                dependencies(manifest, installed),
                manifest.getServerVersion() == null
                        ? ""
                        : manifest.getServerVersion().toString(),
                serverVersionOk(manifest));
    }

    private static List<ModDependency> dependencies(PluginManifest manifest, Map<String, PluginManifest> installed) {
        List<ModDependency> dependencies = new ArrayList<>();
        add(manifest.getDependencies(), false, installed, dependencies);
        add(manifest.getOptionalDependencies(), true, installed, dependencies);
        return dependencies;
    }

    private static void add(
            Map<PluginIdentifier, SemverRange> declared,
            boolean optional,
            Map<String, PluginManifest> installed,
            List<ModDependency> into) {
        if (declared == null) {
            return;
        }
        declared.forEach((id, range) -> {
            String key = id.toString();
            PluginManifest found = installed.get(key);
            if (found == null) {
                for (Map.Entry<String, PluginManifest> entry : installed.entrySet()) {
                    if (entry.getKey().equalsIgnoreCase(key)) {
                        found = entry.getValue();
                    }
                }
            }
            ModDependency.Status status;
            if (found == null) {
                status = ModDependency.Status.MISSING;
            } else if (range != null && found.getVersion() != null && !satisfies(found.getVersion(), range)) {
                status = ModDependency.Status.WRONG_VERSION;
            } else {
                status = ModDependency.Status.OK;
            }
            into.add(new ModDependency(key, range == null ? "" : range.toString(), optional, status));
        });
    }

    private static boolean satisfies(Semver version, SemverRange range) {
        try {
            return range.satisfies(version);
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static boolean serverVersionOk(PluginManifest manifest) {
        SemverRange range = manifest.getServerVersion();
        String running = ManifestUtil.getVersion();
        if (range == null || running == null || running.isBlank()) {
            return true;
        }
        try {
            return range.satisfies(Semver.fromString(running.strip()));
        } catch (RuntimeException unparsableVersion) {
            return true;
        }
    }

    private static boolean enabledAfterRestart(String id, PluginManifest manifest, HytaleServerConfig config) {
        try {
            ModConfig own = config.getModConfig().get(PluginIdentifier.fromString(id));
            if (own != null && own.getEnabled() != null) {
                return own.getEnabled();
            }
        } catch (RuntimeException unparsableModId) {
        }
        return config.getDefaultModsEnabled() && !manifest.isDisabledByDefault();
    }

    private static ModInfo.State state(PluginBase plugin) {
        if (plugin == null) {
            return ModInfo.State.NOT_LOADED;
        }
        PluginState state = plugin.getState();
        if (state == PluginState.FAILED) {
            return ModInfo.State.FAILED;
        }
        return state.isInactive() ? ModInfo.State.DISABLED : ModInfo.State.ENABLED;
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private static <T> Result<T> unknown(String modId) {
        return Result.failure(Error.notFound(
                "Mods.Unknown",
                Text.key("controlcore.errors.mods.unknown", "There is no mod {id}.")
                        .with("id", modId)));
    }
}
