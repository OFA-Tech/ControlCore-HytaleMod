package net.ofatech.controlcore.application.settings;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.SettingPermissionStore;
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
    private static final int MOST_KEPT = 100;
    private static final int MOST_SHOWN = 150;
    private static final String TOO_LARGE = "too-large";
    private static final String NOT_LOADED = "not-loaded";
    /** The rules file is missing and an older version's moved-aside copy is next to it. */
    private static final String OLD_COPY = "old-copy";

    private static final String BROKEN = "broken";
    private static final String TWICE = "twice";
    /** The check itself failed for this file, which says nothing about the file. */
    private static final String FAILED = "failed";
    /** A key that may be shown, with or without the start of a permission rule. */
    private static final Pattern SHOWABLE =
            Pattern.compile("(?:(?:setting|mod|category):)?[A-Za-z0-9_.-]{1,128}(?::[A-Za-z0-9_.-]{1,128})?");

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

        public boolean duplicate() {
            return expected.equals(TWICE);
        }

        /** Whether the file is not used, or will not be. */
        private boolean losesTheFile() {
            return wholeFile() || duplicate();
        }
    }

    /** @param total how many there are; only the first of them are in {@code issues} */
    public record Found(List<Issue> issues, int total) {}

    private final AtomicLong hintSearches = new AtomicLong();
    private final AtomicLong nameSearches = new AtomicLong();
    private boolean busy;
    private CompletableFuture<Found> queued;
    private final SettingsFiles files;
    private final SettingsRegistry settings;
    private final ModCatalog mods;
    private final Scheduler scheduler;
    private final Log log;
    private final OwnFiles ownFiles;
    private final SettingPermissionStore permissionStore;
    private Scheduler.ScheduledTask pending;
    // Null until the first check; the Health page shows it without reading a file.
    private volatile Found last;
    private volatile boolean lastFailed;

    public SettingsCheck(
            SettingsFiles files,
            SettingsRegistry settings,
            ModCatalog mods,
            Scheduler scheduler,
            Log log,
            OwnFiles ownFiles,
            SettingPermissionStore permissionStore) {
        this.ownFiles = ownFiles;
        this.permissionStore = permissionStore;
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
            checkLater().thenAccept(found -> {
                if (found.total() > 0) {
                    log.warn("Problems in ControlCore's settings files: " + found.total()
                            + ". /cc-settings-check lists them.");
                }
            });
        });
    }

    @Override
    public void shutdown() {
        if (pending != null) {
            pending.cancel();
        }
    }

    /** Reads files, so not for a world thread. */
    public Found check() {
        Known known = new Known();
        List<Issue> issues = new ArrayList<>();
        isolated(SettingsFiles.File.SETTINGS, this::checkSettings, known, issues);
        isolated(SettingsFiles.File.VALUES, this::checkValues, known, issues);
        isolated(SettingsFiles.File.PERMISSIONS, this::checkPermissions, known, issues);
        // Stable: what costs a whole file is never cut off by a long list of smaller things.
        issues.sort(Comparator.comparing(issue -> !issue.losesTheFile()));
        Found found = new Found(List.copyOf(issues.subList(0, Math.min(MOST_KEPT, issues.size()))), issues.size());
        last = found;
        return found;
    }

    /** Asked while one is running, the answer is that of one more run after it, which all later askers share. */
    public synchronized CompletableFuture<Found> checkLater() {
        if (busy) {
            if (queued == null) {
                queued = new CompletableFuture<>();
            }
            return queued;
        }
        busy = true;
        CompletableFuture<Found> answer = new CompletableFuture<>();
        launch(answer);
        return answer;
    }

    private void launch(CompletableFuture<Found> answer) {
        try {
            CompletableFuture.supplyAsync(this::check, scheduler::runApart).whenComplete((found, failed) -> {
                lastFailed = failed != null;
                // Answered first: starting the queued run can throw.
                try {
                    if (failed == null) {
                        answer.complete(found);
                    } else {
                        answer.completeExceptionally(failed);
                    }
                } finally {
                    next();
                }
            });
        } catch (Throwable e) {
            lastFailed = true;
            try {
                answer.completeExceptionally(e);
            } finally {
                next();
            }
            Failures.throwIfFatal(e);
        }
    }

    private void next() {
        CompletableFuture<Found> waiting;
        synchronized (this) {
            waiting = queued;
            queued = null;
            busy = waiting != null;
        }
        if (waiting != null) {
            launch(waiting);
        }
    }

    private record Registered(
            List<SettingDefinition<?>> definitions, Set<String> namespaces, Map<String, Set<String>> keys) {}

    /** What a whole check asks more than once, each gathered when first needed so that a failure costs one file. */
    private final class Known {

        private Registered registered;
        private Set<String> installed;
        private final Map<String, Optional<String>> nearNamespaces = new HashMap<>();
        private final Map<String, Optional<String>> nearCategories = new HashMap<>();

        Registered registered() {
            if (registered == null) {
                List<SettingDefinition<?>> definitions = settings.definitions();
                Map<String, Set<String>> keys = definitions.stream()
                        .collect(Collectors.groupingBy(
                                definition -> definition.id().namespace(),
                                Collectors.mapping(definition -> definition.id().key(), Collectors.toSet())));
                registered = new Registered(definitions, keys.keySet(), keys);
            }
            return registered;
        }

        boolean installed(String namespace) {
            if (installed == null) {
                installed = mods.mods().stream()
                        .map(mod -> mod.name().toLowerCase(Locale.ROOT))
                        .collect(Collectors.toSet());
            }
            return installed.contains(namespace.toLowerCase(Locale.ROOT));
        }

        Optional<String> nearNamespace(String typed) {
            return near(nearNamespaces, typed, registered().namespaces());
        }

        Optional<String> nearCategory(String typed, Set<String> categories) {
            return near(nearCategories, typed, categories);
        }

        private Optional<String> near(Map<String, Optional<String>> asked, String typed, Set<String> candidates) {
            return asked.computeIfAbsent(typed, name -> {
                nameSearches.incrementAndGet();
                return closest(name, candidates);
            });
        }
    }

    private void isolated(
            SettingsFiles.File file, BiConsumer<Known, List<Issue>> check, Known known, List<Issue> issues) {
        // Starts with what is there, so a check knows how many are already kept.
        List<Issue> own = new ArrayList<>(issues);
        try {
            check.accept(known, own);
        } catch (Throwable e) {
            Failures.throwIfFatal(e);
            log.error("Could not check " + file.fileName(), Failures.withoutText(e));
            own.add(wholeFile(file, FAILED));
        }
        issues.addAll(own.subList(issues.size(), own.size()));
    }

    /** The entries of a file, after saying so if there are none to be had. */
    private List<SettingsFiles.Entry> read(SettingsFiles.File file, List<Issue> issues) {
        SettingsFiles.Content content = files.entries(file);
        // Moved aside or left closed at start: what is in it is not in use.
        if (file == SettingsFiles.File.PERMISSIONS
                && permissionStore.movedAside().isPresent()) {
            issues.add(wholeFile(file, OLD_COPY));
        } else if (ownFiles.problems().stream()
                        .anyMatch(problem ->
                                problem.file().getFileName().toString().equals(file.fileName()))
                || file == SettingsFiles.File.PERMISSIONS && permissionStore.folderUnlisted()) {
            issues.add(wholeFile(file, NOT_LOADED));
        } else if (content.state() != SettingsFiles.State.READ) {
            issues.add(wholeFile(file, content.state() == SettingsFiles.State.BROKEN ? BROKEN : TOO_LARGE));
        }
        return content.entries();
    }

    public DiagnosticsView.Section section(Translator tr) {
        Found found = last;
        if (lastFailed) {
            // The older answer is not shown: it may no longer be true.
            found = null;
        }
        String state = lastFailed
                ? tr.t("controlcore.settings_check.last_failed")
                : found == null
                        ? tr.t("controlcore.settings_check.not_yet")
                        : found.total() == 0
                                ? tr.t("controlcore.settings_check.none")
                                : tr.t("controlcore.settings_check.found", "count", Integer.toString(found.total()));
        List<DiagnosticsView.Line> lines = new ArrayList<>();
        lines.add(new DiagnosticsView.Line(
                tr.t("controlcore.settings_check.last"),
                state,
                lastFailed || found != null && found.total() > 0,
                "",
                AGAIN,
                tr.t("controlcore.settings_check.again")));
        if (found != null && found.total() > 0) {
            describe(found, tr, false).stream()
                    .flatMap(sentence -> wrapped(sentence).stream())
                    .forEach(line -> lines.add(new DiagnosticsView.Line("", line, true)));
        }
        return new DiagnosticsView.Section(tr.t("controlcore.settings_check.title"), lines);
    }

    /** At most {@value #MOST_LINES} findings, then how many more, and how to edit the files. */
    public List<String> describe(Found found, Translator tr) {
        return describe(found, tr, true);
    }

    private List<String> describe(Found found, Translator tr, boolean joined) {
        List<String> lines = new ArrayList<>();
        found.issues().stream().limit(MOST_LINES).forEach(issue -> {
            List<String> sentences = sentences(issue, tr);
            if (joined) {
                lines.add(String.join(" ", sentences));
            } else {
                lines.addAll(sentences);
            }
        });
        if (found.total() > MOST_LINES) {
            lines.add(tr.t("controlcore.settings_check.more", "count", Integer.toString(found.total() - MOST_LINES)));
        }
        lines.add(tr.t("controlcore.settings_check.files"));
        lines.add(tr.t("controlcore.settings_check.stopped"));
        return lines;
    }

    private List<String> sentences(Issue issue, Translator tr) {
        String file = issue.file().fileName();
        String at = Integer.toString(issue.line());
        boolean rule = issue.file() == SettingsFiles.File.PERMISSIONS;
        if (issue.expected().equals(FAILED)) {
            return List.of(tr.t("controlcore.settings_check.failed", "file", file));
        }
        if (issue.wholeFile()) {
            if (issue.expected().equals(OLD_COPY)) {
                return List.of(tr.t(
                        "controlcore.settings_check.old_copy",
                        "file",
                        file,
                        "copy",
                        permissionStore
                                .movedAside()
                                .map(copy -> copy.getFileName().toString())
                                .orElse("")));
            }
            return issue.expected().equals(NOT_LOADED)
                    ? List.of(
                            tr.t("controlcore.settings_check.not_loaded" + (rule ? "" : "_values"), "file", file),
                            tr.t("controlcore.settings_check.see_saves"))
                    : List.of(tr.t(
                            "controlcore.settings_check."
                                    + (issue.expected().equals(TOO_LARGE)
                                            ? "too_large"
                                            : rule ? "broken" : "unchecked"),
                            "file",
                            file));
        }
        if (issue.duplicate()) {
            // A permissions file stays where it is; a values file is moved aside.
            String kept = rule ? "_rules" : "";
            return issue.key().isEmpty()
                    ? List.of(tr.t("controlcore.settings_check.twice_unnamed" + kept, "file", file, "line", at))
                    : List.of(tr.t(
                            "controlcore.settings_check.twice" + kept, "file", file, "line", at, "key", issue.key()));
        }
        if (!issue.unknownKey()) {
            if (rule) {
                return List.of(tr.t("controlcore.settings_check.rule", "file", file, "line", at, "key", issue.key()));
            }
            // Hytale reads Settings.json as a whole, so one bad value costs all of them.
            String sentence = issue.file() == SettingsFiles.File.SETTINGS ? "wrong_settings" : "wrong";
            return List.of(tr.t(
                    "controlcore.settings_check." + sentence,
                    "file",
                    file,
                    "line",
                    at,
                    "key",
                    issue.key(),
                    "expected",
                    expected(issue, tr)));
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

    private String expected(Issue issue, Translator tr) {
        Optional<SettingType<?>> type = issue.file() == SettingsFiles.File.SETTINGS
                ? Optional.ofNullable(files.settingsKeys().get(issue.key()))
                : SettingId.parse(issue.key())
                        .fold(id -> settings.definition(id).map(SettingDefinition::type), none -> Optional.empty());
        return type.map(found -> tr.translate(found.describeText())).orElse(issue.expected());
    }

    /** The page cuts a long value, so a long sentence goes over several lines. */
    private static List<String> wrapped(String sentence) {
        List<String> lines = new ArrayList<>();
        String rest = sentence;
        while (rest.length() > MOST_SHOWN) {
            int cut = rest.lastIndexOf(' ', MOST_SHOWN);
            cut = cut > 0 ? cut : MOST_SHOWN;
            lines.add(rest.substring(0, cut));
            rest = rest.substring(cut).strip();
        }
        lines.add(rest);
        return lines;
    }

    private void checkPermissions(Known known, List<Issue> issues) {
        List<SettingsFiles.Entry> entries = read(SettingsFiles.File.PERMISSIONS, issues);
        Set<String> present =
                entries.stream().map(entry -> normalized(entry.key())).collect(Collectors.toSet());
        twice(SettingsFiles.File.PERMISSIONS, entries, issues);
        Set<String> namespaces = known.registered().namespaces();
        Set<String> categories = known.registered().definitions().stream()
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
                        issues.add(unknownRule(
                                entry,
                                target,
                                id.namespace(),
                                hint(
                                                issues,
                                                id.key(),
                                                () -> known.registered().keys().get(id.namespace()).stream()
                                                        .filter(key -> !present.contains(SettingPermissionPolicy.SETTING
                                                                + id.namespace() + ":" + key))
                                                        .collect(Collectors.toSet()))
                                        .map(key -> SettingPermissionPolicy.SETTING + id.namespace() + ":" + key)));
                    } else if (!known.installed(id.namespace())) {
                        known.nearNamespace(id.namespace())
                                .ifPresent(namespace -> issues.add(unknownRule(
                                        entry,
                                        target,
                                        namespace,
                                        settings.definition(new SettingId(namespace, id.key()))
                                                .map(found -> SettingPermissionPolicy.SETTING + found.id())
                                                .filter(rule -> !present.contains(rule)))));
                    }
                }
            } else if (target.startsWith(SettingPermissionPolicy.MOD)) {
                String mod = target.substring(SettingPermissionPolicy.MOD.length());
                if (namespaces.contains(mod)) {
                    checkRule(issues, entry, target);
                } else if (!known.installed(mod)) {
                    known.nearNamespace(mod)
                            .ifPresent(namespace -> issues.add(unknownRule(
                                    entry,
                                    NAMEABLE.matcher(mod).matches() ? target : "",
                                    namespace,
                                    Optional.of(SettingPermissionPolicy.MOD + namespace)
                                            .filter(rule -> !present.contains(rule)))));
                }
            } else if (target.startsWith(SettingPermissionPolicy.CATEGORY)) {
                String category = target.substring(SettingPermissionPolicy.CATEGORY.length());
                if (categories.contains(category)) {
                    checkRule(issues, entry, target);
                } else {
                    // With no close name it is likely the category of a mod that is not here.
                    known.nearCategory(category, categories)
                            .ifPresent(name -> issues.add(unknownRule(
                                    entry,
                                    NAMEABLE.matcher(category).matches() ? target : "",
                                    OWN,
                                    Optional.of(SettingPermissionPolicy.CATEGORY + name)
                                            .filter(rule -> !present.contains(rule)))));
                }
            } else {
                // Without its prefix a rule applies to nothing.
                var parsed = SettingId.parse(target);
                boolean defined = parsed.isSuccess()
                        && settings.definition(parsed.value()).isPresent();
                issues.add(unknownRule(
                        entry,
                        parsed.isSuccess() ? target : "",
                        OWN,
                        defined
                                ? Optional.of(SettingPermissionPolicy.SETTING + parsed.value())
                                        .filter(rule -> !present.contains(rule))
                                : Optional.empty()));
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

    private static Issue wholeFile(SettingsFiles.File file, String what) {
        return new Issue(file, 0, "", OWN, Optional.empty(), what);
    }

    private static Issue wrongRule(SettingsFiles.Entry entry, String key) {
        return new Issue(SettingsFiles.File.PERMISSIONS, entry.line(), key, OWN, Optional.empty(), "permission");
    }

    private static String normalized(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
    }

    private void checkSettings(Known registered, List<Issue> issues) {
        Map<String, SettingType<?>> known = files.settingsKeys();
        List<SettingsFiles.Entry> entries = read(SettingsFiles.File.SETTINGS, issues);
        Set<String> present = entries.stream().map(SettingsFiles.Entry::key).collect(Collectors.toSet());
        for (SettingsFiles.Entry entry : entries) {
            SettingType<?> type = known.get(entry.key());
            if (type == null) {
                String shown = NAMEABLE.matcher(entry.key()).matches() ? entry.key() : "";
                issues.add(new Issue(
                        SettingsFiles.File.SETTINGS,
                        entry.line(),
                        shown,
                        OWN,
                        hint(
                                issues,
                                shown,
                                () -> known.keySet().stream()
                                        .filter(key -> !present.contains(key))
                                        .collect(Collectors.toSet())),
                        ""));
                // Hytale's codec takes true or false only: not null, 1, or the word as text.
            } else if (entry.quoted() || !onOrOff(entry.value())) {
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

    private void checkValues(Known known, List<Issue> issues) {
        List<SettingsFiles.Entry> entries = read(SettingsFiles.File.VALUES, issues);
        Set<SettingId> present = entries.stream()
                .map(entry -> SettingId.parse(entry.key()))
                .filter(parsed -> parsed.isSuccess())
                .map(parsed -> parsed.value())
                .collect(Collectors.toSet());
        twice(SettingsFiles.File.VALUES, entries, issues);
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
            } else if (known.registered().namespaces().contains(id.namespace())) {
                issues.add(new Issue(
                        SettingsFiles.File.VALUES,
                        entry.line(),
                        id.toString(),
                        id.namespace(),
                        hint(
                                        issues,
                                        id.key(),
                                        () -> known.registered().keys().get(id.namespace()).stream()
                                                .filter(key -> !present.contains(new SettingId(id.namespace(), key)))
                                                .collect(Collectors.toSet()))
                                .map(key -> id.namespace() + ":" + key),
                        ""));
            } else if (!known.installed(id.namespace())) {
                // A removed mod's keys stay silent, unless its name is a slip of one that is here.
                known.nearNamespace(id.namespace())
                        .ifPresent(namespace -> issues.add(new Issue(
                                SettingsFiles.File.VALUES,
                                entry.line(),
                                id.toString(),
                                namespace,
                                settings.definition(new SettingId(namespace, id.key()))
                                        .map(SettingDefinition::id)
                                        .filter(other -> !present.contains(other))
                                        .map(SettingId::toString),
                                "")));
            }
        }
    }

    private static boolean onOrOff(Optional<String> value) {
        return value.filter(text -> text.equalsIgnoreCase("true") || text.equalsIgnoreCase("false"))
                .isPresent();
    }

    private static boolean fits(SettingType<?> type, Optional<String> value) {
        return value.map(text -> type.parse(text).isSuccess()).orElse(false);
    }

    /** How often a missing key was looked for, for a test of the work's bound. */
    long hintSearches() {
        return hintSearches.get();
    }

    long nameSearches() {
        return nameSearches.get();
    }

    /** Looked for only while the finding it goes with will still be kept. */
    private Optional<String> hint(List<Issue> issues, String typed, Supplier<Set<String>> missing) {
        if (issues.size() >= MOST_KEPT) {
            return Optional.empty();
        }
        hintSearches.incrementAndGet();
        return closest(typed, missing.get());
    }

    private static void twice(SettingsFiles.File file, List<SettingsFiles.Entry> entries, List<Issue> issues) {
        Set<String> seen = new HashSet<>();
        for (SettingsFiles.Entry entry : entries) {
            if (!seen.add(entry.key())) {
                String key = SHOWABLE.matcher(entry.key()).matches() ? entry.key() : "";
                issues.add(new Issue(file, entry.line(), key, OWN, Optional.empty(), TWICE));
            }
        }
    }

    /** The only candidate within two slips and a quarter of the length; nothing when two are as close. */
    static Optional<String> closest(String typed, Set<String> candidates) {
        int most = Math.min(2, typed.length() / 4);
        String best = null;
        int bestAt = most + 1;
        boolean tied = false;
        for (String candidate : candidates) {
            // Before the table is made: a key can be a megabyte long.
            if (Math.abs(candidate.length() - typed.length()) > most) {
                continue;
            }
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
