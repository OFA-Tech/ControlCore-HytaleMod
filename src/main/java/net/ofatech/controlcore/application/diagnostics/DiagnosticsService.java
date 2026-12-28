package net.ofatech.controlcore.application.diagnostics;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.Clash;
import net.ofatech.controlcore.api.DamagedSave;
import net.ofatech.controlcore.api.LinkStatus;
import net.ofatech.controlcore.api.ProtectedSave;
import net.ofatech.controlcore.api.SaveCopy;
import net.ofatech.controlcore.application.clashes.ClashesService;
import net.ofatech.controlcore.application.health.LagSpikeRecorder;
import net.ofatech.controlcore.application.links.LinksService;
import net.ofatech.controlcore.application.maintenance.MaintenanceService;
import net.ofatech.controlcore.application.mods.ModsEditor;
import net.ofatech.controlcore.application.players.ChatFilter;
import net.ofatech.controlcore.application.players.PlayerActService;
import net.ofatech.controlcore.application.saves.SaveAdmin;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsCheck;
import net.ofatech.controlcore.application.slowdown.SlowdownService;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView.Line;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView.Section;
import net.ofatech.controlcore.domain.model.health.LagSpike;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.model.mods.ModsView;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.ReportWriter;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.ports.system.RecentProblems;
import net.ofatech.controlcore.domain.ports.system.ServerHealth;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class DiagnosticsService {

    static final int PROBLEMS_SHOWN = 10;
    static final double MEMORY_WARNING = 0.85;
    static final int SPIKES_SHOWN = 10;
    private static final String BARS = "\u2581\u2582\u2583\u2584\u2585\u2586\u2587\u2588";
    private static final int SAMPLES_PER_BAR = 3;
    static final int SPIKES_AT_MOST = 50;
    static final String SPIKES_MORE = "spikes-more";

    private static final String CONTROLCORE_ID = "OFATech:ControlCore";
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter FILE = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Pattern IPV4 = Pattern.compile("\\b\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?\\b");
    private static final Pattern IPV6 = Pattern.compile("\\[?\\b([0-9a-fA-F]{0,4}:){2,7}[0-9a-fA-F]{0,4}\\b]?(:\\d+)?");
    private static final Pattern SECRET =
            Pattern.compile("(?i)(password|passwd|token|secret|key|dsn)(\\s*[=:]\\s*)(\\S+)");
    private static final Pattern LONG_TOKEN = Pattern.compile("[A-Za-z0-9_\\-+/=.]{40,}");

    private final ServerHealth health;
    private final RecentProblems problems;
    private final ReportWriter reports;
    private final ModsEditor mods;
    private final SaveAdmin saves;
    private final ClashesService clashes;
    private final LinksService links;
    private final SettingPermissionPolicy policy;
    private final Texts texts;
    private final Clock clock;
    private final Log log;

    private final SlowdownService slowdown;
    private final SettingsCheck settingsCheck;
    private final MaintenanceService maintenance;
    private final PlayerActService playerActs;
    private final ModNames modNames;
    private final ChatFilter chatFilter;
    private final EntityHealthSettings entityHealth;
    private final LagSpikeRecorder spikeMonitor;

    public DiagnosticsService(
            ServerHealth health,
            RecentProblems problems,
            ReportWriter reports,
            ModsEditor mods,
            SaveAdmin saves,
            ClashesService clashes,
            LinksService links,
            SettingPermissionPolicy policy,
            Texts texts,
            Clock clock,
            Log log,
            SlowdownService slowdown,
            SettingsCheck settingsCheck,
            MaintenanceService maintenance,
            PlayerActService playerActs,
            ModNames modNames,
            ChatFilter chatFilter,
            EntityHealthSettings entityHealth,
            LagSpikeRecorder spikeMonitor) {
        this.playerActs = playerActs;
        this.modNames = modNames;
        this.chatFilter = chatFilter;
        this.maintenance = maintenance;
        this.slowdown = slowdown;
        this.settingsCheck = settingsCheck;
        this.health = health;
        this.problems = problems;
        this.reports = reports;
        this.mods = mods;
        this.saves = saves;
        this.clashes = clashes;
        this.links = links;
        this.policy = policy;
        this.texts = texts;
        this.clock = clock;
        this.log = log;
        this.entityHealth = entityHealth;
        this.spikeMonitor = spikeMonitor;
    }

    public boolean maySee(Optional<PlayerId> viewer) {
        return viewer.isEmpty() || policy.isAdmin(viewer.get());
    }

    public DiagnosticsView viewedBy(PlayerId viewer) {
        Translator tr = texts.forPlayer(Optional.of(viewer));
        Optional<PlayerId> who = Optional.of(viewer);
        return new DiagnosticsView() {
            private volatile boolean allSpikes;

            @Override
            public List<Section> sections() {
                return maySee(who)
                        ? DiagnosticsService.this.sections(
                                tr, lagSpikes(tr, allSpikes ? SPIKES_AT_MOST : SPIKES_SHOWN, true))
                        : List.of();
            }

            @Override
            public Result<String> writeReport() {
                return DiagnosticsService.this.writeReport(who, tr);
            }

            @Override
            public Result<String> deleteCopy(String id) {
                return saves.deleteCopy(id, who, tr);
            }

            @Override
            public Result<String> act(String action) {
                if (!maySee(who)) {
                    return Result.failure(forbidden());
                }
                if (action.equals(SlowdownService.PAUSE) || action.startsWith(SlowdownService.PAUSE + ":")) {
                    long minutes = pauseMinutes(action.substring(SlowdownService.PAUSE.length()));
                    return slowdown.pause(who, Duration.ofMinutes(minutes))
                            .map(done -> tr.t("controlcore.slowdown.paused", "minutes", minutes));
                }
                return switch (action) {
                    case SlowdownService.RESTORE ->
                        slowdown.restoreNow(who).map(done -> tr.t("controlcore.slowdown.restored"));
                    case SettingsCheck.AGAIN -> {
                        settingsCheck.checkLater();
                        yield Result.success(tr.t("controlcore.settings_check.checking"));
                    }
                    case SPIKES_MORE -> {
                        allSpikes = !allSpikes;
                        yield Result.success(tr.t(
                                allSpikes
                                        ? "controlcore.diagnostics.spikes_all"
                                        : "controlcore.diagnostics.spikes_few"));
                    }
                    default ->
                        Result.failure(Error.notFound(
                                "Diagnostics.UnknownAction",
                                Text.key("controlcore.diagnostics.unknown_action", "There is no button {name} here.")
                                        .with("name", action)));
                };
            }
        };
    }

    /** Nothing after the action means an hour; a bad number becomes one the pause refuses with its own text. */
    private static long pauseMinutes(String suffix) {
        String text = suffix.replaceFirst("^:", "").strip();
        if (text.isEmpty()) {
            return 60;
        }
        try {
            return Math.min(Long.parseLong(text), 100_000);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public List<Section> sections(Translator tr) {
        return sections(tr, lagSpikes(tr, SPIKES_SHOWN, false));
    }

    private List<Section> sections(Translator tr, Section spikes) {
        return List.of(
                server(tr),
                worlds(tr),
                spikes,
                slowdown.section(tr),
                mods(tr),
                links(tr),
                saves(tr),
                settingsCheck.section(tr),
                clashes(tr),
                problems(tr),
                chatFilter(tr));
    }

    public Result<String> writeReport(Optional<PlayerId> who, Translator tr) {
        return writeReportFile(who).map(path -> tr.t("controlcore.diagnostics.report_written", "path", path));
    }

    public Result<String> writeReportFile(Optional<PlayerId> who) {
        if (!maySee(who)) {
            return Result.failure(forbidden());
        }
        Translator english = texts.forServer();
        Instant now = clock.now();
        StringBuilder text = new StringBuilder();
        text.append("ControlCore diagnostics report\n");
        text.append("Written ")
                .append(WHEN.format(now.atZone(ZoneId.systemDefault())))
                .append('\n');
        text.append("Passwords, tokens and IP addresses are removed.\n");
        for (Section section : sections(english)) {
            text.append('\n').append("== ").append(section.title()).append(" ==\n");
            for (Line line : section.lines()) {
                text.append(line.warning() ? "! " : "  ")
                        .append(line.label())
                        .append(": ")
                        .append(line.value())
                        .append('\n');
            }
        }
        String fileName = "report-" + FILE.format(now.atZone(ZoneId.systemDefault())) + ".txt";
        return reports.write(fileName, sanitize(text.toString()))
                .onSuccess(path -> log.info("Wrote diagnostics report " + path));
    }

    static String sanitize(String text) {
        String clean = SECRET.matcher(text).replaceAll("$1$2[hidden]");
        clean = IPV4.matcher(clean).replaceAll("[ip]");
        clean = IPV6.matcher(clean)
                .replaceAll(match -> match.group().contains("::")
                                || match.group().chars().filter(c -> c == ':').count() >= 4
                        ? "[ip]"
                        : match.group());
        return LONG_TOKEN.matcher(clean).replaceAll("[hidden]");
    }

    private Section server(Translator tr) {
        List<Line> lines = new ArrayList<>();
        lines.add(line(tr, "hytale", health.gameVersion(), false));
        lines.add(line(tr, "controlcore", controlCoreVersion(), false));
        ServerHealth.Machine machine = health.machine();
        lines.add(line(tr, "java", machine.java(), false));
        lines.add(line(
                tr,
                "uptime",
                health.bootedAt()
                        .map(boot -> duration(Duration.between(boot, clock.now()), tr))
                        .orElse("?"),
                false));
        lines.add(line(
                tr,
                "players",
                tr.t(
                        "controlcore.diagnostics.value.players",
                        "online",
                        health.playersOnline(),
                        "max",
                        health.maxPlayers()),
                false));
        long used = machine.usedMb();
        long max = machine.maxMb();
        double share = max > 0 ? (double) used / max : 0;
        lines.add(line(
                tr,
                "memory",
                tr.t(
                        "controlcore.diagnostics.value.memory",
                        "used",
                        used,
                        "max",
                        max,
                        "percent",
                        Math.round(share * 100)),
                share >= MEMORY_WARNING));
        String cpu = machine.processCpu() >= 0 && machine.machineCpu() >= 0
                ? tr.t(
                        "controlcore.diagnostics.value.cpu",
                        "server",
                        Math.round(machine.processCpu() * 100),
                        "machine",
                        Math.round(machine.machineCpu() * 100),
                        "cores",
                        machine.cores())
                : tr.t("controlcore.diagnostics.value.cores", "count", machine.cores());
        lines.add(line(tr, "cpu", cpu, false));
        return new Section(tr.t("controlcore.diagnostics.section.server"), lines);
    }

    private Section worlds(Translator tr) {
        List<Line> lines = new ArrayList<>();
        int warning = entityHealth.warning();
        Map<String, List<Double>> recent = spikeMonitor.recentTps();
        for (ServerHealth.WorldHealth world : health.worlds()) {
            double budget = 1000.0 / Math.max(1, world.targetTps());
            boolean behind = world.tickMillis() > budget;
            String state = !world.ticking()
                    ? tr.t("controlcore.diagnostics.value.not_ticking")
                    : world.paused() ? tr.t("controlcore.diagnostics.value.paused") : "";
            String tick = world.tickMillis() < 0
                    ? ""
                    : tr.t(
                            "controlcore.diagnostics.value.tick",
                            "tick",
                            String.format(Locale.ROOT, "%.1f", world.tickMillis()),
                            "budget",
                            String.format(Locale.ROOT, "%.1f", budget));
            String value = tr.t(
                    "controlcore.diagnostics.value.world",
                    "players",
                    world.players(),
                    "chunks",
                    world.chunks(),
                    "tps",
                    world.targetTps());
            if (!tick.isEmpty()) {
                value += " · " + tick;
            }
            if (behind && world.ticking()) {
                value += " · "
                        + tr.t(
                                "controlcore.diagnostics.value.behind",
                                "tps",
                                Math.max(1, Math.round(1000.0 / world.tickMillis())));
            }
            if (!state.isEmpty()) {
                value += " · " + state;
            }
            if (world.entities() >= 0) {
                value += " · "
                        + tr.t("controlcore.diagnostics.value.entities", "count", Integer.toString(world.entities()));
                if (world.entities() > warning) {
                    value += " · "
                            + tr.t("controlcore.diagnostics.value.entities_warn", "limit", Integer.toString(warning));
                }
            }
            lines.add(new Line(
                    world.name(),
                    value,
                    (behind && world.ticking())
                            || !world.ticking()
                            || (world.entities() >= 0 && world.entities() > warning)));
            if (spikeMonitor.historyOn()) {
                lines.add(tpsHistory(tr, world, recent.getOrDefault(world.name(), List.of())));
            }
        }
        if (lines.isEmpty()) {
            lines.add(new Line(
                    tr.t("controlcore.diagnostics.label.worlds"), tr.t("controlcore.diagnostics.value.none"), false));
        }
        return new Section(tr.t("controlcore.diagnostics.section.worlds"), lines);
    }

    private static Line tpsHistory(Translator tr, ServerHealth.WorldHealth world, List<Double> samples) {
        String label = tr.t("controlcore.diagnostics.label.tps_history", "world", world.name());
        if (samples.isEmpty()) {
            return new Line(label, tr.t("controlcore.diagnostics.value.tps_no_data"), false);
        }
        StringBuilder bars = new StringBuilder();
        // One bar a minute, the newest last; the oldest bar may hold less than a minute.
        for (int end = samples.size(); end > 0; end -= SAMPLES_PER_BAR) {
            double minute = samples.subList(Math.max(0, end - SAMPLES_PER_BAR), end).stream()
                    .mapToDouble(Double::doubleValue)
                    .average()
                    .orElse(0);
            int level = (int) Math.round(minute / Math.max(1, world.targetTps()) * (BARS.length() - 1));
            bars.insert(0, BARS.charAt(Math.clamp(level, 0, BARS.length() - 1)));
        }
        var stats = samples.stream().mapToDouble(Double::doubleValue).summaryStatistics();
        return new Line(
                label,
                tr.t(
                        "controlcore.diagnostics.value.tps_history",
                        "bars",
                        bars.toString(),
                        "low",
                        Math.round(stats.getMin()),
                        "average",
                        Math.round(stats.getAverage())),
                false);
    }

    private Section lagSpikes(Translator tr, int limit, boolean button) {
        List<DiagnosticsView.Line> lines = new ArrayList<>();
        if (!spikeMonitor.historyOn()) {
            lines.add(new Line(
                    tr.t("controlcore.diagnostics.label.spikes"),
                    tr.t("controlcore.diagnostics.value.recording_off"),
                    false));
            return new Section(tr.t("controlcore.diagnostics.section.spikes"), lines);
        }
        List<LagSpike> spikes = spikeMonitor.spikes();
        int shown = Math.min(limit, spikes.size());
        for (int i = 0; i < shown; i++) {
            LagSpike spike = spikes.get(i);
            lines.add(new Line(spikeRowLabel(spike), spikeRowValue(spike, tr), false));
        }
        int more = spikes.size() - shown;
        if (button && spikes.size() > SPIKES_SHOWN) {
            lines.add(new Line(
                    tr.t("controlcore.diagnostics.label.more_spikes"),
                    more > 0
                            ? tr.t("controlcore.diagnostics.value.more_spikes", "count", more)
                            : tr.t("controlcore.diagnostics.value.no_more_spikes"),
                    false,
                    "",
                    SPIKES_MORE,
                    tr.t(
                            limit > SPIKES_SHOWN
                                    ? "controlcore.diagnostics.button.fewer_spikes"
                                    : "controlcore.diagnostics.button.more_spikes")));
        } else if (more > 0) {
            lines.add(new Line(
                    tr.t("controlcore.diagnostics.label.more_spikes"),
                    tr.t("controlcore.diagnostics.value.more_spikes", "count", more),
                    false));
        }
        if (lines.isEmpty()) {
            lines.add(new Line(
                    tr.t("controlcore.diagnostics.label.spikes"),
                    tr.t("controlcore.diagnostics.value.no_spikes"),
                    false));
        }
        return new Section(tr.t("controlcore.diagnostics.section.spikes"), lines);
    }

    private static String spikeRowLabel(LagSpike spike) {
        return spike.start().atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                + " " + spike.world();
    }

    private static String spikeRowValue(LagSpike spike, Translator tr) {
        List<String> parts = new ArrayList<>();
        parts.add(tr.t("controlcore.diagnostics.value.spike_length", "seconds", spike.lengthSeconds()));
        if (spike.lowestTps() >= 0) {
            parts.add(tr.t(
                    "controlcore.diagnostics.value.spike_lowest",
                    "tps",
                    String.format(Locale.ROOT, "%.1f", spike.lowestTps())));
        }
        if (spike.worstTickMillis() >= 0) {
            parts.add(tr.t(
                    "controlcore.diagnostics.value.spike_tick", "ms", Integer.toString((int) spike.worstTickMillis())));
        }
        parts.add(tr.t("controlcore.diagnostics.value.spike_players", "players", spike.players()));
        parts.add(tr.t("controlcore.diagnostics.value.spike_entities", "entities", spike.entities()));
        if (!spike.during().isEmpty()) {
            for (String activity : spike.during().split(",")) {
                parts.add(tr.t("controlcore.diagnostics.value.spike_during." + activity));
            }
        }
        return String.join(", ", parts);
    }

    private Section mods(Translator tr) {
        List<Line> lines = new ArrayList<>();
        List<ModsView.Entry> entries = mods.viewedBy(Optional.empty()).list();
        long running = entries.stream().filter(entry -> entry.mod().running()).count();
        long own = entries.stream().filter(entry -> !entry.mod().core()).count();
        lines.add(line(
                tr,
                "mods",
                tr.t("controlcore.diagnostics.value.mods", "running", running, "total", entries.size(), "own", own),
                false));
        boolean failed = false;
        for (ModsView.Entry entry : entries) {
            if (entry.mod().state() == ModInfo.State.FAILED) {
                failed = true;
                lines.add(new Line(entry.mod().name(), tr.t("controlcore.diagnostics.value.failed"), true));
            }
        }
        if (!failed) {
            lines.add(line(tr, "failed", tr.t("controlcore.diagnostics.value.no_failed"), false));
        }
        for (String modId : playerActs.failingMods()) {
            lines.add(new Line(
                    modNames.of(modId).fallbackText(),
                    tr.t("controlcore.diagnostics.value.player_guard_failing", "mod", modId),
                    true));
        }
        return new Section(tr.t("controlcore.diagnostics.section.mods"), lines);
    }

    private Section links(Translator tr) {
        List<Line> lines = new ArrayList<>();
        for (LinkStatus status : links.list(Optional.empty())) {
            boolean warning =
                    status.state() == LinkStatus.State.FAILED || status.state() == LinkStatus.State.WRONG_VERSION;
            lines.add(new Line(
                    tr.translate(status.link().name()),
                    status.link().id() + ": " + links.describe(status, tr),
                    warning));
        }
        if (lines.isEmpty()) {
            lines.add(line(tr, "links", tr.t("controlcore.links.none"), false));
        }
        return new Section(tr.t("controlcore.diagnostics.section.links"), lines);
    }

    // File names only: the report hides long paths as if they were tokens. /cc-saves shows the whole path.
    private Section saves(Translator tr) {
        List<Line> lines = new ArrayList<>();
        for (ProtectedSave save : saves.protectedSaves(Optional.empty())) {
            lines.add(new Line(save.modId(), saves.describe(save, fileName(save.save()), tr), true));
        }
        for (String file : saves.unsaved(Optional.empty())) {
            lines.add(line(tr, "saves", tr.t("controlcore.saves.failing_line", "save", fileName(file)), true));
        }
        for (DamagedSave save : saves.damagedSaves(Optional.empty())) {
            lines.add(new Line(
                    save.modId(), saves.describe(save, fileName(save.save()), fileName(save.keptAs()), tr), true));
        }
        if (policy.unreadable()) {
            lines.add(new Line(
                    tr.t("controlcore.diagnostics.permissions"),
                    policy.madeByNewer()
                            .map(newer -> tr.t(
                                    "controlcore.diagnostics.value.permissions_newer",
                                    "found",
                                    Integer.toString(newer.found()),
                                    "current",
                                    Integer.toString(newer.current())))
                            .or(() -> policy.movedAside()
                                    .map(copy -> tr.t(
                                            "controlcore.diagnostics.value.permissions_old_copy",
                                            "copy",
                                            copy.getFileName().toString())))
                            .orElseGet(() -> tr.t(
                                    policy.folderUnlisted()
                                            ? "controlcore.diagnostics.value.permissions_folder"
                                            : "controlcore.diagnostics.value.permissions_unreadable")),
                    true));
        }
        for (String problem : maintenance.problems(tr)) {
            lines.add(new Line(tr.t("controlcore.maintenance.label"), problem, true));
        }
        if (lines.isEmpty()) {
            lines.add(line(tr, "saves", tr.t("controlcore.saves.all_kept"), false));
        }
        for (SaveCopy copy : saves.copies(Optional.empty())) {
            lines.add(new Line(copy.modId(), saves.describe(copy, fileName(copy.save()), tr), false, copy.id()));
        }
        return new Section(tr.t("controlcore.diagnostics.section.saves"), lines);
    }

    private Section clashes(Translator tr) {
        List<Line> lines = new ArrayList<>();
        for (Clash clash : clashes.list(Optional.empty())) {
            lines.add(new Line(tr.translate(clash.tableName()), clashes.describe(clash, tr), true));
        }
        if (lines.isEmpty()) {
            lines.add(line(tr, "clashes", tr.t("controlcore.clashes.none"), false));
        }
        return new Section(tr.t("controlcore.diagnostics.section.clashes"), lines);
    }

    private static String fileName(String save) {
        return save.substring(save.lastIndexOf('/') + 1);
    }

    private Section problems(Translator tr) {
        List<Line> lines = new ArrayList<>();
        List<RecentProblems.Problem> recent = problems.recent();
        for (RecentProblems.Problem problem : recent.subList(0, Math.min(PROBLEMS_SHOWN, recent.size()))) {
            lines.add(new Line(
                    WHEN.format(problem.at().atZone(ZoneId.systemDefault()))
                            + " "
                            + tr.t(
                                    problem.error()
                                            ? "controlcore.diagnostics.value.error"
                                            : "controlcore.diagnostics.value.warning"),
                    sanitize(problem.message()),
                    problem.error()));
        }
        if (lines.isEmpty()) {
            lines.add(line(tr, "problems", tr.t("controlcore.diagnostics.value.no_problems"), false));
        }
        return new Section(tr.t("controlcore.diagnostics.section.problems"), lines);
    }

    private Section chatFilter(Translator tr) {
        List<Line> lines = new ArrayList<>();
        lines.add(line(
                tr,
                "chat_filter_blocked",
                tr.t("controlcore.diagnostics.value.chat_filter_blocked", "count", chatFilter.blockedCount()),
                false));
        return new Section(tr.t("controlcore.diagnostics.section.chat_filter"), lines);
    }

    private String controlCoreVersion() {
        return mods.viewedBy(Optional.empty()).list().stream()
                .map(ModsView.Entry::mod)
                .filter(mod -> CONTROLCORE_ID.equalsIgnoreCase(mod.id()))
                .map(ModInfo::version)
                .findFirst()
                .orElse("?");
    }

    private static Line line(Translator tr, String key, String value, boolean warning) {
        return new Line(tr.t("controlcore.diagnostics.label." + key), value, warning);
    }

    private static String duration(Duration duration, Translator tr) {
        long minutes = Math.max(0, duration.toMinutes());
        return tr.t(
                "controlcore.diagnostics.value.uptime",
                "days",
                minutes / (60 * 24),
                "hours",
                (minutes / 60) % 24,
                "minutes",
                minutes % 60);
    }

    private static Error forbidden() {
        return Error.forbidden(
                "Diagnostics.Forbidden",
                Text.key("controlcore.errors.diagnostics.forbidden", "Only admins can see diagnostics."));
    }
}
