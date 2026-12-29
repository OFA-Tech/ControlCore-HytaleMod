package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.ModerationApi;
import net.ofatech.controlcore.api.NotificationsApi;
import net.ofatech.controlcore.application.automation.SessionService;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.PlayerWarned;
import net.ofatech.controlcore.domain.event.ReportFiled;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;
import net.ofatech.controlcore.domain.model.moderation.ModerationData.StepUse;
import net.ofatech.controlcore.domain.model.moderation.PlayerReport;
import net.ofatech.controlcore.domain.model.moderation.PlayerWarning;
import net.ofatech.controlcore.domain.model.moderation.PlayerWarning.StepStatus;
import net.ofatech.controlcore.domain.model.moderation.ReportStatus;
import net.ofatech.controlcore.domain.model.moderation.StaffNote;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.ModerationStore;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Everything moderation keeps in its own file. One place decides who may read or write the records,
 * how long they stay and how a player's data is erased.
 */
@AutoService(ModerationApi.class)
public final class ModerationService implements ModerationApi {

    static final int NOTE_LENGTH = 500;
    static final int WARNING_LENGTH = 200;
    private static final Duration WARNING_WINDOW = Duration.ofDays(30);
    private static final Duration WARNING_RETENTION = Duration.ofDays(180);
    /** A note stays this long after the player's last join, unless it is deleted before. */
    static final Duration KEPT_AFTER_LAST_JOIN = Duration.ofDays(365);

    static final String ADDED = "added";
    static final String ERASED = "erased";

    static final int REPORT_TEXT_LENGTH = 200;
    static final int REPORT_CHAT_LINES = 5;
    private static final Duration REPORT_PER_HOUR = Duration.ofHours(1);
    static final int REPORTS_PER_HOUR = 3;
    static final int OPEN_REPORTS_CAP = 200;
    private static final Duration INBOX_FULL_ALERT_INTERVAL = Duration.ofMinutes(10);
    private static final String INBOX_FULL = "Moderation.InboxFull";
    /** A closed report is deleted this long after it was closed. */
    static final Duration REPORT_RETENTION = Duration.ofDays(90);

    private final ModerationStore store;
    private final PlayerRights rights;
    private final PlayerDirectory directory;
    private final PlayerData data;
    private final ChangeHistory history;
    private final Clock clock;
    private final RecentChat chat;
    private final WarningSteps steps;
    private final PlayerModeration actions;
    private final BansService bans;
    private final EventPublisher events;
    private final Log log;
    private final Texts texts;
    private final Players players;
    private final NotificationsApi notifications;
    private final Optional<PlayerId> who;
    private final boolean console;
    private final Shared shared;

    /** The loaded file and report alert cooldown are shared across all {@code actingFor} views. */
    private static final class Shared {
        // Players whose expired records may still be in a kept copy of the file.
        private final Set<PlayerId> uncleared = new HashSet<>();
        private ModerationData loaded;
        private Instant nextInboxFullAlert = Instant.MIN;
    }

    public ModerationService(
            ModerationStore store,
            PlayerRights rights,
            PlayerDirectory directory,
            PlayerData data,
            ChangeHistory history,
            Clock clock,
            RecentChat chat,
            WarningSteps steps,
            PlayerModeration actions,
            BansService bans,
            EventPublisher events,
            Log log,
            Texts texts,
            Players players,
            NotificationsApi notifications) {
        this(
                store,
                rights,
                directory,
                data,
                history,
                clock,
                chat,
                steps,
                actions,
                bans,
                events,
                log,
                texts,
                players,
                notifications,
                Optional.empty(),
                false,
                new Shared());
    }

    private ModerationService(
            ModerationStore store,
            PlayerRights rights,
            PlayerDirectory directory,
            PlayerData data,
            ChangeHistory history,
            Clock clock,
            RecentChat chat,
            WarningSteps steps,
            PlayerModeration actions,
            BansService bans,
            EventPublisher events,
            Log log,
            Texts texts,
            Players players,
            NotificationsApi notifications,
            Optional<PlayerId> who,
            boolean console,
            Shared shared) {
        this.store = store;
        this.rights = rights;
        this.directory = directory;
        this.data = data;
        this.history = history;
        this.clock = clock;
        this.chat = chat;
        this.steps = steps;
        this.actions = actions;
        this.bans = bans;
        this.events = events;
        this.log = log;
        this.texts = texts;
        this.players = players;
        this.notifications = notifications;
        this.who = who;
        this.console = console;
        this.shared = shared;
    }

    @Override
    public ModerationService actingFor(PlayerId staff) {
        return forViewer(Optional.of(Objects.requireNonNull(staff, "staff")));
    }

    /** The same calls for the screen and the commands, which already know who asks. */
    ModerationService forViewer(Optional<PlayerId> viewer) {
        return new ModerationService(
                store,
                rights,
                directory,
                data,
                history,
                clock,
                chat,
                steps,
                actions,
                bans,
                events,
                log,
                texts,
                players,
                notifications,
                viewer,
                viewer.isEmpty(),
                shared);
    }

    @Override
    public Result<Note> note(PlayerId player, String text) {
        Objects.requireNonNull(player, "player");
        if (!rights.mayNote(who)) {
            return Result.failure(forbidden());
        }
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty() || clean.length() > NOTE_LENGTH || clean.chars().anyMatch(Character::isISOControl)) {
            return Result.failure(Error.validation(
                    "Moderation.BadText",
                    Text.key("controlcore.errors.moderation.bad_text", "A note is 1 to 500 characters.")));
        }
        StaffNote note;
        synchronized (shared) {
            ModerationData current = current();
            note = new StaffNote("n-" + UUID.randomUUID().toString().substring(0, 8), clock.now(), player, who, clean);
            List<StaffNote> next = new ArrayList<>(current.notes());
            next.add(note);
            if (!save(new ModerationData(next, current.warnings(), current.steps(), current.reports()))) {
                return Result.failure(notSaved());
            }
        }
        // Outside the lock: listeners of History are other mods' code.
        history.record(Kind.PLAYER, PlayerChange.NOTE.target(player, directory.nameOf(player)), "", ADDED, false);
        return Result.success(shown(note));
    }

    @Override
    public Result<List<Note>> notes(PlayerId player) {
        Objects.requireNonNull(player, "player");
        if (!rights.mayNote(who)) {
            return Result.failure(forbidden());
        }
        synchronized (shared) {
            ModerationData found = current();
            if (!store.readable()) {
                return Result.failure(notRead());
            }
            return Result.success(found.notes().stream()
                    .filter(note -> note.player().equals(player))
                    .map(ModerationService::shown)
                    .toList());
        }
    }

    @Override
    public Result<Integer> forget(PlayerId player) {
        Objects.requireNonNull(player, "player");
        if (!rights.mayForget(who)) {
            return Result.failure(forbidden());
        }
        int removed;
        synchronized (shared) {
            // What is on disk, not what has been trimmed in memory: a record of this player that could not be
            // removed from the file must not be reported as forgotten.
            ModerationData stored = stored();
            if (!store.usable()) {
                return Result.failure(notSaved());
            }
            List<StaffNote> kept = stored.notes().stream()
                    .filter(note -> !note.player().equals(player))
                    .toList();
            List<PlayerWarning> warnings = stored.warnings().stream()
                    .filter(warning -> !warning.player().equals(player))
                    .toList();
            List<StepUse> stepUses = stored.steps().stream()
                    .filter(step -> !step.player().equals(player))
                    .toList();
            List<PlayerReport> reports = stored.reports().stream()
                    .filter(report -> !report.reporter().equals(player)
                            && !report.reported().equals(player))
                    .toList();
            removed = stored.notes().size()
                    - kept.size()
                    + stored.warnings().size()
                    - warnings.size()
                    + stored.reports().size()
                    - reports.size();
            // Save even when the player is absent from memory: a hand edit may hold their records.
            if (!save(new ModerationData(kept, warnings, stepUses, reports))) {
                return Result.failure(notSaved());
            }
            if (!store.deleteCopies(Set.of(player))) {
                return Result.failure(
                        Error.failure(
                                "Moderation.NotSaved",
                                Text.key(
                                        "controlcore.errors.moderation.copies_remain",
                                        "A copy of the moderation file could not be removed. The player is not fully forgotten.")));
            }
        }
        history.record(Kind.PLAYER, PlayerChange.FORGET.target(player, directory.nameOf(player)), "", ERASED, false);
        return Result.success(removed);
    }

    public boolean mayWarn() {
        return (console || who.isPresent()) && rights.may(who, PlayerRights.WARN);
    }

    @Override
    public Result<WarningReceipt> warn(PlayerId player, String reason) {
        Objects.requireNonNull(player, "player");
        if (!mayWarn()) {
            return Result.failure(forbidden());
        }
        if (!directory.known(player)) {
            return Result.failure(PlayerErrors.unknown(player.value().toString()));
        }
        String name = directory.nameOf(player);
        Optional<Error> refusal = PlayerRights.self(who, player).or(() -> rights.protects(who, player, name));
        if (refusal.isPresent()) {
            return Result.failure(refusal.get());
        }
        String clean = reason == null ? "" : reason.strip();
        if (clean.isEmpty() || clean.length() > WARNING_LENGTH || clean.chars().anyMatch(Character::isISOControl)) {
            return Result.failure(Error.validation(
                    "Moderation.BadReason",
                    Text.key("controlcore.errors.moderation.bad_reason", "A warning reason is 1 to 200 characters.")));
        }
        PlayerWarning warning;
        Optional<WarningSteps.Step> step;
        int count;
        synchronized (shared) {
            Instant now = clock.now();
            ModerationData data = current();
            count = 1
                    + (int) data.warnings().stream()
                            .filter(found ->
                                    found.player().equals(player) && found.at().isAfter(now.minus(WARNING_WINDOW)))
                            .count();
            step = data.steps().stream().anyMatch(use -> use.player().equals(player) && use.count() == count)
                    ? Optional.empty()
                    : steps.at(count);
            warning = new PlayerWarning(
                    UUID.randomUUID().toString(),
                    now,
                    player,
                    who,
                    clean,
                    step.map(WarningSteps.Step::label).orElse(""),
                    step.isPresent() ? PlayerWarning.StepStatus.PENDING : PlayerWarning.StepStatus.NONE);
            List<PlayerWarning> next = new ArrayList<>(data.warnings());
            next.add(warning);
            List<StepUse> used = new ArrayList<>(data.steps());
            if (step.isPresent()) {
                used.add(new StepUse(player, count, now));
            }
            if (!save(new ModerationData(data.notes(), next, used, data.reports()))) {
                return Result.failure(notSaved());
            }
        }
        history.record(Kind.PLAYER, PlayerChange.WARNING.target(player, name), "", ADDED, false);
        if (step.isPresent()) {
            warning = finishStep(warning, step.get());
        }
        Warning shown = shown(warning);
        events.publish(new PlayerWarned(
                shown.id(), player, count, shown.stepStatus() == StepStatus.RAN ? shown.step() : Optional.empty()));
        return Result.success(new WarningReceipt(shown, count));
    }

    private static PlayerWarning.StepStatus outcome(boolean ran) {
        return ran ? PlayerWarning.StepStatus.RAN : PlayerWarning.StepStatus.FAILED;
    }

    private PlayerWarning finishStep(PlayerWarning warning, WarningSteps.Step step) {
        PlayerWarning.StepStatus status = PlayerWarning.StepStatus.FAILED;
        try {
            // The saved rule is the server's action. Never pass the warning reason into a punishment or its History.
            PlayerId player = warning.player();
            Optional<PlayerId> server = Optional.empty();
            Translator tr = texts.forPlayer(who);
            status = switch (step.action()) {
                case "mute" ->
                    actions.muteNoShorter(player, step.duration(), tr)
                            .map(muted -> outcome(muted.isSuccess()))
                            .orElse(PlayerWarning.StepStatus.KEPT);
                case "kick" ->
                    outcome(!players.concealed(who, player)
                            && actions.kick(server, player, "", tr).isSuccess());
                case "ban" ->
                    outcome(bans.commitBan(server, player, step.duration(), "", tr)
                            .isSuccess());
                default -> PlayerWarning.StepStatus.FAILED;
            };
        } catch (RuntimeException failure) {
            log.error("A warning step failed", Failures.withoutText(failure));
        }
        PlayerWarning finished = warning.withStatus(status);
        synchronized (shared) {
            ModerationData data = stored();
            if (data.warnings().contains(warning)) {
                List<PlayerWarning> next = data.warnings().stream()
                        .map(found -> found.equals(warning) ? finished : found)
                        .toList();
                save(new ModerationData(data.notes(), next, data.steps(), data.reports()));
            }
        }
        return finished;
    }

    @Override
    public Result<List<Warning>> warnings(PlayerId player) {
        Objects.requireNonNull(player, "player");
        if (who.filter(player::equals).isEmpty() && !mayWarn()) {
            return Result.failure(forbidden());
        }
        synchronized (shared) {
            ModerationData data = current();
            if (!store.readable()) {
                return Result.failure(notRead());
            }
            return Result.success(data.warnings().stream()
                    .filter(warning -> warning.player().equals(player))
                    .map(this::shown)
                    .toList());
        }
    }

    @Override
    public Result<Boolean> deleteWarning(PlayerId player, String id) {
        Objects.requireNonNull(player, "player");
        if (!mayWarn()) {
            return Result.failure(forbidden());
        }
        String name = directory.nameOf(player);
        Optional<Error> refusal = PlayerRights.self(who, player).or(() -> rights.protects(who, player, name));
        if (refusal.isPresent()) {
            return Result.failure(refusal.get());
        }
        synchronized (shared) {
            ModerationData data = stored();
            if (!store.usable()) {
                return Result.failure(notSaved());
            }
            List<PlayerWarning> kept = data.warnings().stream()
                    .filter(warning ->
                            !warning.player().equals(player) || !warning.id().equals(id))
                    .toList();
            if (kept.size() == data.warnings().size()) {
                return Result.failure(Error.notFound(
                        "Moderation.WarningNotFound",
                        Text.key("controlcore.errors.moderation.warning_not_found", "That warning was not found.")));
            }
            if (!save(new ModerationData(data.notes(), kept, data.steps(), data.reports()))) {
                return Result.failure(notSaved());
            }
        }
        history.record(Kind.PLAYER, PlayerChange.WARNING_DELETED.target(player, name), "", ERASED, false);
        return Result.success(true);
    }

    /**
     * File a report about a player. The reporter is the player who acts ({@code who}); the reported player is never
     * told. Refuses self-reports, reports about admins, a repeat report while one is open, more than
     * {@link #REPORTS_PER_HOUR} from the same reporter in an hour, and a report when {@link #OPEN_REPORTS_CAP} are
     * already open. Copies up to {@link #REPORT_CHAT_LINES} public chat lines of the reported player at report time.
     * Never writes the reason, the text or the chat lines to History, events or the log.
     */
    public Result<PlayerReport> report(PlayerId reporter, PlayerId reported, String reason, String text) {
        Objects.requireNonNull(reporter, "reporter");
        Objects.requireNonNull(reported, "reported");
        // A report is filed by the player who acts.
        if (!who.filter(reporter::equals).isPresent()) {
            return Result.failure(forbidden());
        }
        if (reporter.equals(reported)) {
            return Result.failure(Error.validation(
                    "Moderation.ReportSelf",
                    Text.key("controlcore.errors.moderation.report_self", "You can't report yourself.")));
        }
        String name = directory.nameOf(reported);
        if (rights.isAdmin(reported)) {
            return Result.failure(PlayerErrors.protectedAdmin(name));
        }
        String cleanReason = reason == null ? "" : reason.strip();
        if (!PlayerReport.REASONS.contains(cleanReason)) {
            return Result.failure(Error.validation(
                    "Moderation.BadReportReason",
                    Text.key(
                            "controlcore.errors.moderation.bad_report_reason",
                            "Pick a reason: spam, abuse, cheating, griefing or other.")));
        }
        String cleanText = text == null ? "" : text.strip();
        if (cleanText.length() > REPORT_TEXT_LENGTH || cleanText.chars().anyMatch(Character::isISOControl)) {
            return Result.failure(Error.validation(
                    "Moderation.BadReportText",
                    Text.key(
                            "controlcore.errors.moderation.bad_report_text",
                            "The report text is up to 200 characters.")));
        }
        Result<PlayerReport> filed = saveReport(reporter, reported, name, cleanReason, cleanText);
        if (filed.isFailure()) {
            if (filed.error().code().equals(INBOX_FULL)) {
                tellStaffInboxFull(reported);
            }
            return filed;
        }
        // Outside the lock: listeners of events are other mods' code. No text of the report leaves here.
        PlayerReport report = filed.value();
        events.publish(new ReportFiled(report.id(), reported));
        return Result.success(reportReceipt(report));
    }

    private Result<PlayerReport> saveReport(
            PlayerId reporter, PlayerId reported, String name, String reason, String text) {
        synchronized (shared) {
            Instant now = clock.now();
            ModerationData data = current();
            long recent = data.reports().stream()
                    .filter(found ->
                            found.reporter().equals(reporter) && found.at().isAfter(now.minus(REPORT_PER_HOUR)))
                    .count();
            if (recent >= REPORTS_PER_HOUR) {
                return Result.failure(Error.validation(
                        "Moderation.ReportRateLimited",
                        Text.key(
                                "controlcore.errors.moderation.report_rate_limited",
                                "You have already filed 3 reports in the last hour. Wait before filing another.")));
            }
            boolean duplicate = data.reports().stream()
                    .anyMatch(found -> found.reporter().equals(reporter)
                            && found.reported().equals(reported)
                            && found.status() == ReportStatus.OPEN);
            if (duplicate) {
                return Result.failure(Error.validation(
                        "Moderation.ReportOpen",
                        Text.key(
                                        "controlcore.errors.moderation.report_open",
                                        "You already have an open report about {player}.")
                                .with("player", name)));
            }
            long open = data.reports().stream()
                    .filter(found -> found.status() == ReportStatus.OPEN)
                    .count();
            if (open >= OPEN_REPORTS_CAP) {
                return Result.failure(Error.failure(
                        INBOX_FULL,
                        Text.key(
                                "controlcore.errors.moderation.inbox_full",
                                "The reports inbox is full: 200 reports are open. Close some before filing another.")));
            }
            List<PlayerReport.ReportLine> lines = chat.of(reported, REPORT_CHAT_LINES).stream()
                    .map(line -> new PlayerReport.ReportLine(line.player(), line.name(), line.text(), line.at()))
                    .toList();
            PlayerReport report = new PlayerReport(
                    "r-" + UUID.randomUUID().toString().substring(0, 8),
                    now,
                    reporter,
                    reported,
                    reason,
                    text,
                    ReportStatus.OPEN,
                    Optional.empty(),
                    Optional.empty(),
                    lines);
            List<PlayerReport> next = new ArrayList<>(data.reports());
            next.add(report);
            if (!save(new ModerationData(data.notes(), data.warnings(), data.steps(), next))) {
                return Result.failure(notSaved());
            }
            return Result.success(report);
        }
    }

    Result<String> reportShown(Optional<PlayerId> reporter, PlayerId id, String reason, String text, Translator tr) {
        if (reporter.isEmpty()) {
            return Result.failure(PlayerErrors.playersOnly());
        }
        return report(reporter.get(), id, reason, text)
                .map(found -> tr.t("controlcore.moderation.report_filed", "player", directory.nameOf(id)));
    }

    CompletableFuture<Result<String>> reportNamed(String player, String reason, String text, Translator tr) {
        return directory.withPlayer(player, id -> PlayerDirectory.completed(reportShown(who, id, reason, text, tr)));
    }

    /**
     * Staff see all reports except those about themselves, open first. Other players see only their own receipts.
     */
    public Result<List<PlayerReport>> reports() {
        return readReports(rights.mayReport(who));
    }

    /** The staff inbox only. Never substitutes the viewer's receipts if their right is revoked. */
    public Result<List<PlayerReport>> staffReports() {
        return rights.mayReport(who) ? readReports(true) : Result.failure(forbidden());
    }

    private Result<List<PlayerReport>> readReports(boolean staff) {
        synchronized (shared) {
            ModerationData data = current();
            if (!store.readable()) {
                return Result.failure(notRead());
            }
            List<PlayerReport> all = new ArrayList<>(data.reports());
            who.ifPresent(viewer -> all.removeIf(report -> report.reported().equals(viewer)));
            if (staff) {
                all.sort((first, second) -> {
                    int order =
                            Boolean.compare(second.status() == ReportStatus.OPEN, first.status() == ReportStatus.OPEN);
                    if (order != 0) {
                        return order;
                    }
                    return second.at().compareTo(first.at());
                });
                return Result.success(all);
            }
            PlayerId me = who.orElseThrow();
            return Result.success(all.stream()
                    .filter(found -> found.reporter().equals(me))
                    .map(ModerationService::reportReceipt)
                    .toList());
        }
    }

    private static PlayerReport reportReceipt(PlayerReport report) {
        return new PlayerReport(
                report.id(),
                null,
                null,
                null,
                "",
                "",
                report.status() == ReportStatus.OPEN ? ReportStatus.OPEN : ReportStatus.CLOSED,
                Optional.empty(),
                Optional.empty(),
                List.of());
    }

    /** Whether the People form may be shown. Filing checks the same target rules again on press. */
    public boolean mayReportPlayer(PlayerId target) {
        return who.isPresent() && !who.get().equals(target) && !rights.isAdmin(target);
    }

    /**
     * Close an open report. Staff with the Reports right (or an admin) may close a report about another player, but
     * never one about themselves, and never one about an admin unless they are an admin. Rights are checked again at
     * the moment of the action.
     */
    public Result<Boolean> close(String reportId, boolean asNotNeeded) {
        Objects.requireNonNull(reportId, "reportId");
        if (who.isEmpty() || !rights.mayReport(who)) {
            return Result.failure(forbidden());
        }
        synchronized (shared) {
            ModerationData data = stored();
            if (!store.usable()) {
                return Result.failure(notSaved());
            }
            PlayerReport found = data.reports().stream()
                    .filter(report -> report.id().equals(reportId))
                    .findFirst()
                    .orElse(null);
            if (found == null || who.filter(found.reported()::equals).isPresent()) {
                return Result.failure(Error.notFound(
                        "Moderation.ReportNotFound",
                        Text.key("controlcore.errors.moderation.report_not_found", "That report was not found.")));
            }
            if (found.status() != ReportStatus.OPEN) {
                return Result.failure(Error.validation(
                        "Moderation.ReportAlreadyClosed",
                        Text.key(
                                "controlcore.errors.moderation.report_already_closed",
                                "That report is already closed.")));
            }
            String targetName = directory.nameOf(found.reported());
            Optional<Error> protectedAdmin = rights.protects(who, found.reported(), targetName);
            if (protectedAdmin.isPresent()) {
                return Result.failure(protectedAdmin.get());
            }
            PlayerReport finished = new PlayerReport(
                    found.id(),
                    found.at(),
                    found.reporter(),
                    found.reported(),
                    found.reason(),
                    found.text(),
                    asNotNeeded ? ReportStatus.NOT_NEEDED : ReportStatus.CLOSED,
                    who,
                    Optional.of(clock.now()),
                    found.lines());
            List<PlayerReport> next = data.reports().stream()
                    .map(report -> report.id().equals(reportId) ? finished : report)
                    .toList();
            if (!save(new ModerationData(data.notes(), data.warnings(), data.steps(), next))) {
                return Result.failure(notSaved());
            }
        }
        return Result.success(true);
    }

    CompletableFuture<Result<String>> warnNamed(String player, String reason, Translator tr) {
        if (!mayWarn()) {
            return PlayerDirectory.completed(Result.failure(forbidden()));
        }
        return directory.resolve(player, id -> warnShown(id, reason, tr));
    }

    public Result<String> warnShown(PlayerId id, String reason, Translator tr) {
        return warn(id, reason).map(receipt -> {
            Warning warning = receipt.warning();
            String key = switch (warning.stepStatus()) {
                case RAN -> "controlcore.moderation.warning_step_ran";
                case FAILED -> "controlcore.moderation.warning_step_failed";
                case KEPT -> "controlcore.moderation.warning_step_kept";
                default -> "controlcore.moderation.warning_saved";
            };
            return tr.t(key, "player", directory.nameOf(id), "count", receipt.count(), "step", stepLabel(warning, tr));
        });
    }

    public String warningLine(Warning warning, Translator tr) {
        return tr.t(
                "controlcore.moderation.warning_line",
                "at",
                warning.at().toString().substring(0, 10),
                "staff",
                warning.staff().map(directory::nameOf).orElse(tr.t("controlcore.moderation.a_moderator")),
                "reason",
                warning.reason(),
                "step",
                switch (warning.stepStatus()) {
                    case FAILED -> tr.t("controlcore.moderation.step_not_run", "step", stepLabel(warning, tr));
                    case PENDING -> tr.t("controlcore.moderation.step_unconfirmed", "step", stepLabel(warning, tr));
                    case KEPT -> tr.t("controlcore.moderation.step_kept", "step", stepLabel(warning, tr));
                    default -> stepLabel(warning, tr);
                });
    }

    private static String stepLabel(Warning warning, Translator tr) {
        return warning.step()
                .map(step -> {
                    String[] parts = step.split(" ", 2);
                    return tr.t("controlcore.moderation.step_" + parts[0], "length", parts.length == 2 ? parts[1] : "");
                })
                .orElseGet(() -> tr.t("controlcore.moderation.step_none"));
    }

    private Warning shown(PlayerWarning warning) {
        return new Warning(
                warning.id(),
                warning.at(),
                warning.player(),
                who.filter(warning.player()::equals).isPresent() ? Optional.empty() : warning.staff(),
                warning.reason(),
                Optional.of(warning.step()).filter(step -> !step.isEmpty()),
                StepStatus.valueOf(warning.status().name()));
    }

    /** The sentence the screen and the commands show after {@link #forget}. */
    Result<String> forgotten(PlayerId player, Translator tr) {
        return forget(player)
                .map(removed -> tr.t("controlcore.moderation.forgotten", "player", directory.nameOf(player)));
    }

    Result<String> noted(PlayerId player, String text, Translator tr) {
        return note(player, text).map(note -> tr.t("controlcore.moderation.noted", "player", directory.nameOf(player)));
    }

    CompletableFuture<Result<String>> noteNamed(String player, String text, Translator tr) {
        return directory.resolve(player, id -> noted(id, text, tr));
    }

    CompletableFuture<Result<List<String>>> notesNamed(String player, Translator tr) {
        return directory.withPlayer(player, id -> PlayerDirectory.completed(noteLines(id, tr)));
    }

    CompletableFuture<Result<String>> forgetNamed(String player, Translator tr) {
        return directory.resolve(player, id -> forgotten(id, tr));
    }

    /** The notes of a player as lines for the screen and the commands. */
    Result<List<String>> noteLines(PlayerId player, Translator tr) {
        return notes(player)
                .map(found -> found.stream()
                        .map(note -> tr.t(
                                "controlcore.moderation.note_line",
                                "at",
                                note.at().toString().substring(0, 10),
                                "staff",
                                note.staff().map(directory::nameOf).orElse(tr.t("controlcore.moderation.console")),
                                "text",
                                note.text()))
                        .toList());
    }

    /** The loaded file, without what has been kept too long. Called inside {@code synchronized (shared)}. */
    private ModerationData current() {
        stored();
        Instant now = clock.now();
        List<StaffNote> alive = shared.loaded.notes().stream()
                .filter(note -> !expired(note, now))
                .toList();
        List<PlayerWarning> warnings = shared.loaded.warnings().stream()
                .filter(warning -> warning.at().isAfter(now.minus(WARNING_RETENTION)))
                .toList();
        List<StepUse> recentSteps = shared.loaded.steps().stream()
                .filter(step -> step.at().isAfter(now.minus(WARNING_WINDOW)))
                .toList();
        List<PlayerReport> aliveReports = shared.loaded.reports().stream()
                .filter(report -> {
                    if (report.status() == ReportStatus.OPEN) {
                        return true;
                    }
                    return report.closedAt()
                            .filter(closed -> closed.isAfter(now.minus(REPORT_RETENTION)))
                            .isPresent();
                })
                .toList();
        if (alive.size() != shared.loaded.notes().size()
                || warnings.size() != shared.loaded.warnings().size()
                || recentSteps.size() != shared.loaded.steps().size()
                || aliveReports.size() != shared.loaded.reports().size()) {
            shared.loaded.notes().stream()
                    .filter(note -> expired(note, now))
                    .forEach(note -> shared.uncleared.add(note.player()));
            shared.loaded.warnings().stream()
                    .filter(warning -> !warning.at().isAfter(now.minus(WARNING_RETENTION)))
                    .forEach(warning -> shared.uncleared.add(warning.player()));
            shared.loaded.reports().stream()
                    .filter(report -> report.status() != ReportStatus.OPEN
                            && report.closedAt()
                                    .filter(closed -> !closed.isAfter(now.minus(REPORT_RETENTION)))
                                    .isPresent())
                    .flatMap(report -> List.of(report.reporter(), report.reported()).stream())
                    .forEach(shared.uncleared::add);
            ModerationData trimmed = new ModerationData(alive, warnings, recentSteps, aliveReports);
            // Written when it can be; kept for later when the file cannot be written right now.
            if (store.usable() && store.save(trimmed)) {
                shared.loaded = trimmed;
            } else {
                return trimmed;
            }
        }
        if (!shared.uncleared.isEmpty() && store.deleteCopies(Set.copyOf(shared.uncleared))) {
            shared.uncleared.clear();
        }
        return shared.loaded;
    }

    /** The file as loaded, with nothing trimmed. Called inside {@code synchronized (shared)}. */
    private ModerationData stored() {
        if (shared.loaded == null) {
            shared.loaded = store.load();
        }
        return shared.loaded;
    }

    /** A year after the later of the player's last join and the note itself: a new note is never deleted at once. */
    private boolean expired(StaffNote note, Instant now) {
        if (directory.online(note.player())) {
            return false;
        }
        Instant lastJoin = instant(note.player(), SessionService.LAST_SEEN).orElse(note.at());
        Instant from = lastJoin.isAfter(note.at()) ? lastJoin : note.at();
        return from.plus(KEPT_AFTER_LAST_JOIN).isBefore(now);
    }

    private Optional<Instant> instant(PlayerId id, String key) {
        try {
            return data.get(id, key).map(Instant::parse);
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private boolean save(ModerationData next) {
        if (!store.usable() || !store.save(next)) {
            return false;
        }
        shared.loaded = next;
        return true;
    }

    private void tellStaffInboxFull(PlayerId reported) {
        List<PlayerId> recipients = players.online().stream()
                .map(PlayerInfo::id)
                .filter(player -> !player.equals(reported))
                .filter(player -> rights.mayReport(Optional.of(player)))
                .toList();
        if (recipients.isEmpty()) {
            return;
        }
        synchronized (shared) {
            Instant now = clock.now();
            if (now.isBefore(shared.nextInboxFullAlert)) {
                return;
            }
            shared.nextInboxFullAlert = now.plus(INBOX_FULL_ALERT_INTERVAL);
        }
        for (PlayerId player : recipients) {
            Translator tr = texts.forPlayer(Optional.of(player));
            notifications.toast(
                    player,
                    tr.t("controlcore.moderation.reports"),
                    tr.t("controlcore.errors.moderation.inbox_full"),
                    ToastLevel.WARNING,
                    10);
        }
    }

    private static Note shown(StaffNote note) {
        return new Note(note.id(), note.at(), note.player(), note.staff(), note.text());
    }

    private static Error forbidden() {
        return Error.forbidden(
                "Moderation.Forbidden",
                Text.key("controlcore.errors.moderation.forbidden", "You are not allowed to do that."));
    }

    private static Error notRead() {
        return Error.failure(
                "Moderation.NotRead",
                Text.key(
                        "controlcore.errors.moderation.not_read",
                        "The moderation file could not be read, so the notes can't be shown. It is left as it is. The server log has the details."));
    }

    private static Error notSaved() {
        return Error.failure(
                "Moderation.NotSaved",
                Text.key(
                        "controlcore.errors.moderation.not_saved",
                        "The moderation file could not be written, so nothing was saved. The server log has the details."));
    }
}
