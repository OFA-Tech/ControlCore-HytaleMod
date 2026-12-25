package net.ofatech.controlcore.application.links;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Function;
import net.ofatech.controlcore.api.Answers;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.api.Link;
import net.ofatech.controlcore.api.LinkStatus;
import net.ofatech.controlcore.api.LinkStatus.State;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Result;

public final class LinksService {

    /** The fields that change are guarded by the entry itself; other mods' code never runs while it is locked. */
    private static final class Entry {

        final Link link;
        final Setting<Boolean> wanted;
        final Set<Class<?>> offered = ConcurrentHashMap.newKeySet();
        private LinkStatus status;
        private RunningLink running;
        private boolean removed;

        /** The runs of the needed mods this link last started with; null while it is off. */
        private List<Optional<Object>> modRuns;

        Entry(Link link, Setting<Boolean> wanted) {
            this.link = link;
            this.wanted = wanted;
            if (wanted.get()) {
                set(State.WAITING, waiting());
            } else {
                set(State.OFF_BY_ADMIN, offByAdmin());
            }
        }

        synchronized LinkStatus status() {
            return status;
        }

        void set(State state, Text reason) {
            status = new LinkStatus(link, state, reason);
        }
    }

    private final Map<String, Entry> entries = new ConcurrentSkipListMap<>();
    private final Services services = new Services();
    private final SettingsRegistry settings;
    private final ModCatalog mods;
    private final ControlCoreEvents events;
    private final SettingPermissionPolicy policy;
    private final Texts texts;
    private final Log log;
    private volatile boolean started;

    public LinksService(
            SettingsRegistry settings,
            ModCatalog mods,
            ControlCoreEvents events,
            SettingPermissionPolicy policy,
            Texts texts,
            Log log) {
        this.settings = settings;
        this.mods = mods;
        this.events = events;
        this.policy = policy;
        this.texts = texts;
        this.log = log;
    }

    public Subscription register(Link link) {
        Guard.notNull(link, "link");
        Entry entry = new Entry(link, switchFor(link));
        Entry old = entries.put(link.id(), entry);
        if (old != null) {
            remove(old);
        }
        if (started) {
            start(entry);
        }
        return () -> {
            entries.remove(link.id(), entry);
            remove(entry);
        };
    }

    public boolean maySee(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    public List<LinkStatus> list(Optional<PlayerId> who) {
        return maySee(who) ? entries.values().stream().map(Entry::status).toList() : List.of();
    }

    public <S, R> Optional<R> askFirst(Class<S> service, Function<? super S, ? extends R> question) {
        for (Services.Offer offer : services.of(service)) {
            Optional<R> answer = ask(service, offer, question, new TreeSet<>());
            if (answer.isPresent()) {
                return answer;
            }
        }
        return Optional.empty();
    }

    public <S, R> Answers<R> askAll(Class<S> service, Function<? super S, ? extends R> question) {
        Set<String> failed = new TreeSet<>();
        List<R> values = new ArrayList<>();
        for (Services.Offer offer : services.of(service)) {
            Optional<R> answer = ask(service, offer, question, failed);
            answer.ifPresent(values::add);
        }
        // Last, so a link that another thread switches off during the question is still named.
        for (Entry entry : entries.values()) {
            if (entry.offered.contains(service) && entry.status().state() == State.FAILED) {
                failed.add(entry.link.id());
            }
        }
        return new Answers<>(values, List.copyOf(failed));
    }

    public String describe(LinkStatus status, Translator tr) {
        return status.state() == State.ON
                ? tr.t("controlcore.links.on")
                : tr.t("controlcore.links.off", "reason", tr.translate(status.reason()));
    }

    public String line(LinkStatus status, Translator tr) {
        return tr.t(
                "controlcore.links.line",
                "id",
                status.link().id(),
                "name",
                tr.translate(status.link().name()),
                "state",
                describe(status, tr));
    }

    void serverStarted() {
        if (!started) {
            started = true;
            entries.values().forEach(this::start);
        }
    }

    /** Hytale does not announce that a mod was unloaded, so this looks. A reloaded mod is a new run with new classes. */
    void checkMods() {
        for (Entry entry : entries.values()) {
            List<Optional<Object>> before;
            synchronized (entry) {
                before = entry.modRuns;
            }
            if (before != null && !sameRuns(before, modRuns(entry.link))) {
                stop(entry, State.WAITING, waiting());
                start(entry);
            }
        }
    }

    void settingChanged(SettingId id) {
        for (Entry entry : entries.values()) {
            if (!switchId(entry.link).equals(id)) {
                continue;
            }
            if (!entry.wanted.get()) {
                stop(entry, State.OFF_BY_ADMIN, offByAdmin());
                report(entry);
            } else if (started) {
                start(entry);
            } else {
                stop(entry, State.WAITING, waiting());
            }
        }
    }

    void stopAll() {
        entries.values().forEach(LinksService::remove);
        entries.clear();
    }

    private void start(Entry entry) {
        RunningLink run = null;
        synchronized (entry) {
            if (entry.running != null || entry.removed) {
                return;
            }
            if (entry.wanted.get()) {
                run = newRun(entry);
                entry.running = run;
            } else {
                entry.set(State.OFF_BY_ADMIN, offByAdmin());
            }
        }
        if (run != null) {
            start(entry, run);
        }
        report(entry);
    }

    private void start(Entry entry, RunningLink run) {
        List<Optional<Object>> modRuns = modRuns(entry.link);
        synchronized (entry) {
            if (entry.running == run) {
                entry.modRuns = modRuns;
            }
        }
        try {
            Optional<LinkStatus> missing = missing(entry.link);
            if (missing.isPresent()) {
                finish(entry, run, missing.get().state(), missing.get().reason());
                return;
            }
            entry.link.start().accept(run);
        } catch (Throwable e) {
            log.error("Link " + entry.link.id() + " could not start", e);
            Failures.throwIfFatal(e);
            finish(
                    entry,
                    run,
                    State.FAILED,
                    Text.key("controlcore.links.reason.start_failed", "failed to start: {error}")
                            .with("error", e));
            return;
        }
        synchronized (entry) {
            if (entry.running == run) {
                entry.set(State.ON, Text.of(""));
            }
        }
    }

    private RunningLink newRun(Entry entry) {
        RunningLink[] run = new RunningLink[1];
        run[0] = new RunningLink(entry.link.id(), entry.offered, services, events, log, cause -> {
            log.error(
                    "Link " + entry.link.id() + " failed " + RunningLink.MAX_FAILURES
                            + " times in a row and is switched off",
                    cause);
            finish(
                    entry,
                    run[0],
                    State.FAILED,
                    Text.key("controlcore.links.reason.failed", "failed {count} times in a row: {error}")
                            .with("count", RunningLink.MAX_FAILURES, "error", cause));
        });
        return run[0];
    }

    private Optional<LinkStatus> missing(Link link) {
        if (link.needs().isEmpty()) {
            return Optional.empty();
        }
        List<ModInfo> installed = mods.mods();
        for (Link.Needs need : link.needs()) {
            Optional<ModInfo> found = installed.stream()
                    .filter(mod -> mod.id().equalsIgnoreCase(need.modId()) && mod.running())
                    .findFirst();
            if (found.isEmpty() || mods.running(need.modId()).isEmpty()) {
                return Optional.of(new LinkStatus(
                        link,
                        State.MISSING_MOD,
                        Text.key("controlcore.links.reason.missing", "{mod} is not installed or not running")
                                .with("mod", need.modId())));
            }
            String version = found.get().version();
            if (!mods.fits(version, need.versions())) {
                return Optional.of(new LinkStatus(
                        link,
                        State.WRONG_VERSION,
                        Text.key("controlcore.links.reason.version", "needs {mod} {versions}, found {found}")
                                .with("mod", need.modId(), "versions", need.versions(), "found", version)));
            }
        }
        return Optional.empty();
    }

    private List<Optional<Object>> modRuns(Link link) {
        return link.needs().stream().map(need -> mods.running(need.modId())).toList();
    }

    private static boolean sameRuns(List<Optional<Object>> before, List<Optional<Object>> now) {
        for (int i = 0; i < before.size(); i++) {
            if (before.get(i).orElse(null) != now.get(i).orElse(null)) {
                return false;
            }
        }
        return true;
    }

    private static void finish(Entry entry, RunningLink run, State state, Text reason) {
        synchronized (entry) {
            if (entry.running == run) {
                entry.running = null;
                entry.set(state, reason);
            }
        }
        run.stop();
    }

    private static void stop(Entry entry, State state, Text reason) {
        RunningLink run;
        synchronized (entry) {
            run = entry.running;
            entry.running = null;
            entry.modRuns = null;
            entry.set(state, reason);
        }
        if (run != null) {
            run.stop();
        }
    }

    private static void remove(Entry entry) {
        synchronized (entry) {
            entry.removed = true;
        }
        stop(entry, State.WAITING, waiting());
    }

    private <S, R> Optional<R> ask(
            Class<S> service, Services.Offer offer, Function<? super S, ? extends R> question, Set<String> failed) {
        try {
            R answer = question.apply(service.cast(offer.provider()));
            offer.part().succeeded();
            return Optional.ofNullable(answer);
        } catch (Throwable e) {
            Failures.throwIfFatal(e);
            failed.add(offer.link().id());
            offer.part().failed(e);
            return Optional.empty();
        }
    }

    private void report(Entry entry) {
        Translator tr = texts.forServer();
        log.info(tr.t("controlcore.links.logged", "link", line(entry.status(), tr)));
    }

    private Setting<Boolean> switchFor(Link link) {
        SettingId id = switchId(link);
        Result<Setting<Boolean>> registered =
                settings.register(SettingDefinition.server(id.namespace(), id.key(), SettingType.bool(), true)
                        .named(link.name())
                        .describedAs(link.description())
                        .inCategory(Text.key("controlcore.links.category", "Links between mods")));
        if (registered.isFailure()) {
            throw new DomainException(registered.error().description());
        }
        return registered.value();
    }

    private static SettingId switchId(Link link) {
        SettingId id = SettingId.of(link.id());
        return new SettingId(id.namespace(), "link-" + id.key());
    }

    private static Text waiting() {
        return Text.key("controlcore.links.reason.waiting", "waits until the server has started");
    }

    private static Text offByAdmin() {
        return Text.key("controlcore.links.reason.admin", "switched off by an admin");
    }
}
