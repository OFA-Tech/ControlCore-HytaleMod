package net.ofatech.controlcore.application.settings;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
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
    private static final Set<String> SIDES = Set.of("view", "edit");
    private static final int MOST_LINES = 30;
    private static final String NOT_LOADED = "not-loaded";
    private static final String BROKEN = "broken";

    /** The Health page's button. */
    public static final String AGAIN = "settings.check";

    /**
     * @param key empty when the text does not look like a key, so it is never shown
     * @param line 0 for a finding about the whole file
     * @param expected what the value should be, empty for an unknown key
     */
    public record Issue(
            SettingsFiles.File file,
            int line,
            String key,
            String namespace,
            Optional<String> suggestion,
            String expected) {

        public boolean wholeFile() {
            return line == 0;
        }

        public boolean unknownKey() {
            return expected.isEmpty();
        }
    }

    private final SettingsFiles files;
    private final SettingsRegistry settings;
    private final ModCatalog mods;
    private final Scheduler scheduler;
    private final Log log;
    private final OwnFiles ownFiles;
    private Scheduler.ScheduledTask pending;
    // Null until the first check; the Health page shows it without reading a file.
    private volatile List<Issue> last;

    public SettingsCheck(
            SettingsFiles files,
            SettingsRegistry settings,
            ModCatalog mods,
            Scheduler scheduler,
            Log log,
            OwnFiles ownFiles) {
        this.ownFiles = ownFiles;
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
        checkPermissions(issues);
        last = List.copyOf(issues);
        return last;
    }

    public CompletableFuture<List<Issue>> checkLater() {
        return CompletableFuture.supplyAsync(this::check, scheduler::runApart);
    }

    public DiagnosticsView.Section section(Translator tr) {
        List<Issue> found = last;
        String state = found == null
                ? tr.t("controlcore.settings_check.not_yet")
                : found.isEmpty()
                        ? tr.t("controlcore.settings_check.none")
                        : tr.t("controlcore.settings_check.found", "count", Integer.toString(found.size()));
        List<DiagnosticsView.Line> lines = new ArrayList<>();
        lines.add(new DiagnosticsView.Line(
                tr.t("controlcore.settings_check.last"),
                state,
                found != null && !found.isEmpty(),
                "",
                AGAIN,
                tr.t("controlcore.settings_check.again")));
        if (found != null && !found.isEmpty()) {
            // A line per sentence: the page cuts long values.
            describe(found, tr, false).forEach(line -> lines.add(new DiagnosticsView.Line("", line, true)));
        }
        return new DiagnosticsView.Section(tr.t("controlcore.settings_check.title"), lines);
    }

    /** At most {@value #MOST_LINES} findings, then how many more, and how to edit the files. */
    public List<String> describe(List<Issue> issues, Translator tr) {
        return describe(issues, tr, true);
    }

    private List<String> describe(List<Issue> issues, Translator tr, boolean joined) {
        List<String> lines = new ArrayList<>();
        issues.stream().limit(MOST_LINES).forEach(issue -> {
            List<String> sentences = sentences(issue, tr);
            if (joined) {
                lines.add(String.join(" ", sentences));
            } else {
                lines.addAll(sentences);
            }
        });
        if (issues.size() > MOST_LINES) {
            lines.add(tr.t("controlcore.settings_check.more", "count", Integer.toString(issues.size() - MOST_LINES)));
        }
        lines.add(tr.t("controlcore.settings_check.stopped"));
        return lines;
    }

    private List<String> sentences(Issue issue, Translator tr) {
        String file = issue.file().fileName();
        String at = Integer.toString(issue.line());
        boolean rule = issue.file() == SettingsFiles.File.PERMISSIONS;
        if (issue.wholeFile()) {
            return issue.expected().equals(NOT_LOADED)
                    ? List.of(
                            tr.t("controlcore.settings_check.not_loaded", "file", file),
                            tr.t("controlcore.settings_check.see_saves"))
                    : List.of(tr.t("controlcore.settings_check.broken", "file", file));
        }
        if (!issue.unknownKey()) {
            return List.of(
                    rule
                            ? tr.t("controlcore.settings_check.rule", "file", file, "line", at, "key", issue.key())
                            : tr.t(
                                    "controlcore.settings_check.wrong",
                                    "file",
                                    file,
                                    "line",
                                    at,
                                    "key",
                                    issue.key(),
                                    "expected",
                                    issue.expected()));
        }
        String mod = settings.modName(issue.namespace()).fallbackText();
        List<String> sentences = new ArrayList<>();
        sentences.add(
                issue.key().isEmpty()
                        ? tr.t("controlcore.settings_check.unnamed", "file", file, "line", at)
                        : tr.t(
                                "controlcore.settings_check.unknown",
                                "file",
                                file,
                                "line",
                                at,
                                "key",
                                issue.key(),
                                "mod",
                                mod));
        issue.suggestion()
                .ifPresent(suggestion ->
                        sentences.add(tr.t("controlcore.settings_check.suggest", "suggestion", suggestion)));
        if (rule) {
            sentences.add(tr.t("controlcore.settings_check.protection"));
        }
        return sentences;
    }

    private void checkPermissions(List<Issue> issues) {
        String permissions = SettingsFiles.File.PERMISSIONS.fileName();
        // Moved aside or left closed at start: the rules in it are not in use.
        if (ownFiles.problems().stream()
                .anyMatch(problem -> problem.file().getFileName().toString().equals(permissions))) {
            issues.add(wholeFile(NOT_LOADED));
        } else if (files.unreadable(SettingsFiles.File.PERMISSIONS)) {
            issues.add(wholeFile(BROKEN));
        }
        List<SettingsFiles.Entry> entries = files.entries(SettingsFiles.File.PERMISSIONS);
        Set<String> present =
                entries.stream().map(entry -> normalized(entry.key())).collect(Collectors.toSet());
        Set<String> namespaces = settings.definitions().stream()
                .map(definition -> definition.id().namespace())
                .collect(Collectors.toSet());
        Set<String> categories = settings.definitions().stream()
                .map(definition -> normalized(definition.category()))
                .filter(category -> !category.isEmpty())
                .collect(Collectors.toSet());
        for (SettingsFiles.Entry entry : entries) {
            if (entry.absent()) {
                continue;
            }
            String target = normalized(entry.key());
            if (target.startsWith(SettingPermissionPolicy.SETTING)) {
                var parsed = SettingId.parse(target.substring(SettingPermissionPolicy.SETTING.length()));
                if (parsed.isFailure()) {
                    issues.add(unknownRule(entry, "", OWN, Optional.empty()));
                } else if (settings.definition(parsed.value()).isPresent()) {
                    checkRule(issues, entry, target);
                } else {
                    SettingId id = parsed.value();
                    if (namespaces.contains(id.namespace())) {
                        Set<String> missing = settings.definitions().stream()
                                .map(SettingDefinition::id)
                                .filter(other -> other.namespace().equals(id.namespace())
                                        && !present.contains(SettingPermissionPolicy.SETTING + other))
                                .map(SettingId::key)
                                .collect(Collectors.toSet());
                        issues.add(unknownRule(
                                entry,
                                target,
                                id.namespace(),
                                closest(id.key(), missing)
                                        .map(key -> SettingPermissionPolicy.SETTING + id.namespace() + ":" + key)));
                    } else if (!installed(id.namespace())) {
                        closest(id.namespace(), namespaces)
                                .ifPresent(namespace -> issues.add(unknownRule(
                                        entry,
                                        target,
                                        namespace,
                                        Optional.of(SettingPermissionPolicy.SETTING + namespace + ":" + id.key()))));
                    }
                }
            } else if (target.startsWith(SettingPermissionPolicy.MOD)) {
                String mod = target.substring(SettingPermissionPolicy.MOD.length());
                if (namespaces.contains(mod)) {
                    checkRule(issues, entry, target);
                } else if (!installed(mod)) {
                    closest(mod, namespaces)
                            .ifPresent(namespace -> issues.add(unknownRule(
                                    entry,
                                    NAMEABLE.matcher(mod).matches() ? target : "",
                                    namespace,
                                    Optional.of(SettingPermissionPolicy.MOD + namespace))));
                }
            } else if (target.startsWith(SettingPermissionPolicy.CATEGORY)) {
                String category = target.substring(SettingPermissionPolicy.CATEGORY.length());
                if (categories.contains(category)) {
                    checkRule(issues, entry, target);
                } else {
                    issues.add(unknownRule(
                            entry,
                            NAMEABLE.matcher(category).matches() ? target : "",
                            OWN,
                            closest(category, categories).map(name -> SettingPermissionPolicy.CATEGORY + name)));
                }
            } else {
                // Without its prefix a rule applies to nothing.
                var parsed = SettingId.parse(target);
                boolean known = parsed.isSuccess()
                        && settings.definition(parsed.value()).isPresent();
                issues.add(unknownRule(
                        entry,
                        parsed.isSuccess() ? target : "",
                        OWN,
                        known ? Optional.of(SettingPermissionPolicy.SETTING + parsed.value()) : Optional.empty()));
            }
        }
    }

    private void checkRule(List<Issue> issues, SettingsFiles.Entry entry, String target) {
        if (entry.fields().isEmpty()) {
            issues.add(wrongRule(entry, target));
            return;
        }
        Map<String, Optional<String>> fields = entry.fields().get();
        fields.forEach((name, text) -> {
            if (!SIDES.contains(name)) {
                Set<String> missing =
                        SIDES.stream().filter(side -> !fields.containsKey(side)).collect(Collectors.toSet());
                issues.add(unknownRule(
                        entry,
                        NAMEABLE.matcher(name).matches() ? target + " " + name : "",
                        OWN,
                        closest(name, missing)));
            } else if (text.isEmpty() || !isNode(text.get())) {
                issues.add(wrongRule(entry, target + " " + name));
            }
        });
    }

    private static boolean isNode(String text) {
        try {
            SettingPermission.of(text);
            return true;
        } catch (DomainException invalid) {
            return false;
        }
    }

    private static Issue unknownRule(
            SettingsFiles.Entry entry, String key, String namespace, Optional<String> suggestion) {
        return new Issue(SettingsFiles.File.PERMISSIONS, entry.line(), key, namespace, suggestion, "");
    }

    private static Issue wholeFile(String what) {
        return new Issue(SettingsFiles.File.PERMISSIONS, 0, "", OWN, Optional.empty(), what);
    }

    private static Issue wrongRule(SettingsFiles.Entry entry, String key) {
        return new Issue(SettingsFiles.File.PERMISSIONS, entry.line(), key, OWN, Optional.empty(), "permission");
    }

    private static String normalized(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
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
