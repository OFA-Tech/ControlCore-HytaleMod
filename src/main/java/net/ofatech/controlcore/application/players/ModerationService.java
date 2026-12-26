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
import net.ofatech.controlcore.application.automation.SessionService;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.PlayerWarned;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;
import net.ofatech.controlcore.domain.model.moderation.ModerationData.StepUse;
import net.ofatech.controlcore.domain.model.moderation.PlayerWarning;
import net.ofatech.controlcore.domain.model.moderation.StaffNote;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.ModerationStore;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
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

    private final ModerationStore store;
    private final PlayerRights rights;
    private final PlayerDirectory directory;
    private final PlayerData data;
    private final ChangeHistory history;
    private final Clock clock;
    private final WarningSteps steps;
    private final PlayerModeration actions;
    private final BansService bans;
    private final EventPublisher events;
    private final Log log;
    private final Texts texts;
    private final Optional<PlayerId> who;
    private final boolean console;
    private final Shared shared;

    /** What every {@code actingFor} view shares: the loaded file. */
    private static final class Shared {
        // Players whose expired records may still be in a kept copy of the file.
        private final Set<PlayerId> uncleared = new HashSet<>();
        private ModerationData loaded;
    }

    public ModerationService(
            ModerationStore store,
            PlayerRights rights,
            PlayerDirectory directory,
            PlayerData data,
            ChangeHistory history,
            Clock clock,
            WarningSteps steps,
            PlayerModeration actions,
            BansService bans,
            EventPublisher events,
            Log log,
            Texts texts) {
        this(
                store,
                rights,
                directory,
                data,
                history,
                clock,
                steps,
                actions,
                bans,
                events,
                log,
                texts,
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
            WarningSteps steps,
            PlayerModeration actions,
            BansService bans,
            EventPublisher events,
            Log log,
            Texts texts,
            Optional<PlayerId> who,
            boolean console,
            Shared shared) {
        this.store = store;
        this.rights = rights;
        this.directory = directory;
        this.data = data;
        this.history = history;
        this.clock = clock;
        this.steps = steps;
        this.actions = actions;
        this.bans = bans;
        this.events = events;
        this.log = log;
        this.texts = texts;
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
                steps,
                actions,
                bans,
                events,
                log,
                texts,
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
            if (!save(new ModerationData(next, current.warnings(), current.steps()))) {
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
            removed = stored.notes().size() - kept.size() + stored.warnings().size() - warnings.size();
            // Save even when the player is absent from memory: a hand edit may hold their records.
            if (!save(new ModerationData(kept, warnings, stepUses))) {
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
            if (!save(new ModerationData(data.notes(), next, used))) {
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
                case "kick" -> outcome(actions.kick(server, player, "", tr).isSuccess());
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
                save(new ModerationData(data.notes(), next, data.steps()));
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
            if (!save(new ModerationData(data.notes(), kept, data.steps()))) {
                return Result.failure(notSaved());
            }
        }
        history.record(Kind.PLAYER, PlayerChange.WARNING_DELETED.target(player, name), "", ERASED, false);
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
        if (alive.size() != shared.loaded.notes().size()
                || warnings.size() != shared.loaded.warnings().size()
                || recentSteps.size() != shared.loaded.steps().size()) {
            shared.loaded.notes().stream()
                    .filter(note -> expired(note, now))
                    .forEach(note -> shared.uncleared.add(note.player()));
            shared.loaded.warnings().stream()
                    .filter(warning -> !warning.at().isAfter(now.minus(WARNING_RETENTION)))
                    .forEach(warning -> shared.uncleared.add(warning.player()));
            ModerationData trimmed = new ModerationData(alive, warnings, recentSteps);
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
