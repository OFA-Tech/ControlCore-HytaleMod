package net.ofatech.controlcore.application.settings;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.config.SettingsFiles;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.ports.system.Log;

/** Finds keys and values in the settings files that ControlCore does not understand. Changes nothing. */
@AutoService(FeatureModule.class)
public final class SettingsCheck implements FeatureModule {

    /** Late enough for mods to have registered their settings. */
    private static final Duration AFTER_START = Duration.ofSeconds(30);

    private static final Pattern NAMEABLE = Pattern.compile("[A-Za-z0-9_.-]{1,128}");
    private static final String OWN = "controlcore";

    /**
     * @param key empty when the text does not look like a key, so it is never shown
     * @param expected what the value should be, empty for an unknown key
     */
    public record Issue(
            SettingsFiles.File file,
            int line,
            String key,
            String namespace,
            Optional<String> suggestion,
            String expected) {

        public boolean unknownKey() {
            return expected.isEmpty();
        }
    }

    private final SettingsFiles files;
    private final SettingsRegistry settings;
    private final ModCatalog mods;
    private final Scheduler scheduler;
    private final Log log;
    private Scheduler.ScheduledTask pending;

    public SettingsCheck(
            SettingsFiles files, SettingsRegistry settings, ModCatalog mods, Scheduler scheduler, Log log) {
        this.files = files;
        this.settings = settings;
        this.mods = mods;
        this.scheduler = scheduler;
        this.log = log;
    }

    @Override
    public void setup(ModuleContext context) {}

    @Override
    public void start(ModuleContext context) {
        pending = scheduler.runLater(AFTER_START, () -> {
            int found = check().size();
            if (found > 0) {
                log.warn("Problems in ControlCore's settings files: " + found + ". /cc-settings-check lists them.");
            }
        });
    }

    @Override
    public void shutdown() {
        if (pending != null) {
            pending.cancel();
        }
    }

    /** Reads files, so not for a world thread. */
    public List<Issue> check() {
        List<Issue> issues = new ArrayList<>();
        checkSettings(issues);
        checkValues(issues);
        return issues;
    }

    private void checkSettings(List<Issue> issues) {
        Map<String, SettingType<?>> known = files.settingsKeys();
        List<SettingsFiles.Entry> entries = files.entries(SettingsFiles.File.SETTINGS);
        Set<String> present = entries.stream().map(SettingsFiles.Entry::key).collect(Collectors.toSet());
        for (SettingsFiles.Entry entry : entries) {
            SettingType<?> type = known.get(entry.key());
            if (type == null) {
                Set<String> missing = known.keySet().stream()
                        .filter(key -> !present.contains(key))
                        .collect(Collectors.toSet());
                String shown = NAMEABLE.matcher(entry.key()).matches() ? entry.key() : "";
                issues.add(
                        new Issue(SettingsFiles.File.SETTINGS, entry.line(), shown, OWN, closest(shown, missing), ""));
                // Hytale's codec takes true or false, not the same word as text.
            } else if (!entry.absent() && (entry.quoted() || !fits(type, entry.value()))) {
                issues.add(new Issue(
                        SettingsFiles.File.SETTINGS,
                        entry.line(),
                        entry.key(),
                        OWN,
                        Optional.empty(),
                        type.describe()));
            }
        }
    }

    private void checkValues(List<Issue> issues) {
        List<SettingsFiles.Entry> entries = files.entries(SettingsFiles.File.VALUES);
        Set<SettingId> present = entries.stream()
                .map(entry -> SettingId.parse(entry.key()))
                .filter(parsed -> parsed.isSuccess())
                .map(parsed -> parsed.value())
                .collect(Collectors.toSet());
        Set<String> namespaces = settings.definitions().stream()
                .map(definition -> definition.id().namespace())
                .collect(Collectors.toSet());
        for (SettingsFiles.Entry entry : entries) {
            var parsed = SettingId.parse(entry.key());
            if (parsed.isFailure()) {
                issues.add(new Issue(SettingsFiles.File.VALUES, entry.line(), "", OWN, Optional.empty(), ""));
                continue;
            }
            SettingId id = parsed.value();
            Optional<SettingDefinition<?>> definition = settings.definition(id);
            if (definition.isPresent()) {
                SettingType<?> type = definition.get().type();
                if (!entry.absent() && !fits(type, entry.value())) {
                    issues.add(new Issue(
                            SettingsFiles.File.VALUES,
                            entry.line(),
                            id.toString(),
                            id.namespace(),
                            Optional.empty(),
                            type.describe()));
                }
            } else if (namespaces.contains(id.namespace())) {
                Set<String> missing = settings.definitions().stream()
                        .map(SettingDefinition::id)
                        .filter(other -> other.namespace().equals(id.namespace()) && !present.contains(other))
                        .map(SettingId::key)
                        .collect(Collectors.toSet());
                issues.add(new Issue(
                        SettingsFiles.File.VALUES,
                        entry.line(),
                        id.toString(),
                        id.namespace(),
                        closest(id.key(), missing).map(key -> id.namespace() + ":" + key),
                        ""));
            } else if (!installed(id.namespace())) {
                // A removed mod's keys stay silent, unless its name is a slip of one that is here.
                closest(id.namespace(), namespaces)
                        .ifPresent(namespace -> issues.add(new Issue(
                                SettingsFiles.File.VALUES,
                                entry.line(),
                                id.toString(),
                                namespace,
                                Optional.of(namespace + ":" + id.key()),
                                "")));
            }
        }
    }

    private static boolean fits(SettingType<?> type, Optional<String> value) {
        return value.map(text -> type.parse(text).isSuccess()).orElse(false);
    }

    private boolean installed(String namespace) {
        return mods.mods().stream().anyMatch(mod -> mod.name().equalsIgnoreCase(namespace));
    }

    /** The only candidate within two slips and a quarter of the length; nothing when two are as close. */
    static Optional<String> closest(String typed, Set<String> candidates) {
        int most = Math.min(2, typed.length() / 4);
        String best = null;
        int bestAt = most + 1;
        boolean tied = false;
        for (String candidate : candidates) {
            int distance = distance(typed.toLowerCase(Locale.ROOT), candidate.toLowerCase(Locale.ROOT));
            if (distance < bestAt) {
                best = candidate;
                bestAt = distance;
                tied = false;
            } else if (distance == bestAt) {
                tied = true;
            }
        }
        return tied || bestAt > most ? Optional.empty() : Optional.ofNullable(best);
    }

    /** Edit distance where swapping two neighbouring letters counts as one change. */
    private static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            d[i][0] = i;
        }
        for (int j = 0; j <= b.length(); j++) {
            d[0][j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
                }
            }
        }
        return d[a.length()][b.length()];
    }
}
