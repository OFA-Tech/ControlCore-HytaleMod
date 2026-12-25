package net.ofatech.controlcore.application.frequencies;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.history.HeldChanges;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.domain.event.FrequencyChanged;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.frequency.Frequency;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.text.Names;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.FrequencyFile;
import net.ofatech.controlcore.domain.ports.config.SaveFiles;
import net.ofatech.controlcore.domain.ports.config.SaveFiles.Stored;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The frequencies of all mods. {@code who} is the player a change or a question is for, and empty for a mod with full
 * rights. To anybody else, another player's private frequency is the same as none.
 */
public final class FrequencyService {

    public static final int MOST_EACH = 32;
    private static final int VERSION = 1;
    private static final int SHORT_ID = 8;
    private static final Duration RETRY = Duration.ofSeconds(10);

    private final FrequencyFile file;
    private final SavesService saves;
    private final SaveFiles files;
    private final SettingPermissionPolicy policy;
    private final PlayerDirectory directory;
    private final ChangeRecorder history;
    private final EventPublisher publisher;
    private final Clock clock;
    private final Log log;

    // Never changed, only replaced, so world threads read it without a lock.
    private volatile Map<String, Frequency> state;
    private boolean broken;
    // Set while the file could not be opened, so it is read again. A damaged file is not tried again.
    private volatile Instant retryAt;

    public FrequencyService(
            FrequencyFile file,
            SavesService saves,
            SaveFiles files,
            SettingPermissionPolicy policy,
            PlayerDirectory directory,
            ChangeRecorder history,
            EventPublisher publisher,
            Clock clock,
            Log log) {
        this.file = file;
        this.saves = saves;
        this.files = files;
        this.policy = policy;
        this.directory = directory;
        this.history = history;
        this.publisher = publisher;
        this.clock = clock;
        this.log = log;
    }

    public List<Frequency> all(Optional<PlayerId> who) {
        return state().values().stream().filter(one -> sees(who, one)).toList();
    }

    public List<Frequency> visibleTo(PlayerId player, Optional<PlayerId> who) {
        Guard.notNull(player, "player");
        return all(who).stream().filter(one -> sees(Optional.of(player), one)).toList();
    }

    public Optional<Frequency> find(String id, Optional<PlayerId> who) {
        return Optional.ofNullable(state().get(Guard.notNull(id, "id"))).filter(one -> sees(who, one));
    }

    public boolean mayUse(PlayerId player, String id, Optional<PlayerId> who) {
        Guard.notNull(player, "player");
        return mayAskAbout(player, who) && find(id, Optional.of(player)).isPresent();
    }

    public boolean mayManage(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    private boolean mayAskAbout(PlayerId player, Optional<PlayerId> who) {
        return who.equals(Optional.of(player)) || mayManage(who);
    }

    private boolean sees(Optional<PlayerId> who, Frequency one) {
        return one.isPublic() || mayAskAbout(one.owner(), who);
    }

    public Result<Frequency> create(PlayerId owner, String name, boolean open, Optional<PlayerId> who) {
        Guard.notNull(owner, "owner");
        if (!mayAskAbout(owner, who)) {
            return forbidden();
        }
        return change(now -> {
            Optional<Error> refused = badName(name).or(() -> noRoom(now, owner, name));
            if (refused.isPresent()) {
                return Result.failure(refused.get());
            }
            Frequency made = new Frequency(UUID.randomUUID().toString(), owner, name.strip(), open, clock.now());
            return Result.success(new Step(made.id(), Optional.empty(), Optional.of(made)));
        });
    }

    public Result<Frequency> rename(String id, String name, Optional<PlayerId> who) {
        return edit(id, who, (now, one) -> {
            Optional<Error> refused = badName(name)
                    .or(() -> name.strip().equalsIgnoreCase(one.name())
                            ? Optional.empty()
                            : taken(now, one.owner(), name));
            return refused.isPresent() ? Result.failure(refused.get()) : Result.success(one.named(name.strip()));
        });
    }

    public Result<Frequency> setPublic(String id, boolean open, Optional<PlayerId> who) {
        return edit(id, who, (now, one) -> Result.success(one.open(open)));
    }

    public Result<Void> delete(String id, Optional<PlayerId> who) {
        Result<Frequency> done =
                change(now -> owned(now, id, who).map(one -> new Step(one.id(), Optional.of(one), Optional.empty())));
        return done.isFailure() ? Result.failure(done.error()) : Result.success();
    }

    /** The one meant by a name or the start of an id, among those the player sees; their own come first. */
    public Result<Frequency> named(PlayerId who, String typed, Translator tr) {
        String wanted = typed.strip();
        List<Frequency> seen = all(Optional.of(who));
        List<Frequency> found = seen.stream()
                .filter(one -> one.owner().equals(who) && one.name().equalsIgnoreCase(wanted))
                .toList();
        if (found.isEmpty() && wanted.length() >= SHORT_ID) {
            found = seen.stream().filter(one -> one.id().startsWith(wanted)).toList();
        }
        if (found.isEmpty()) {
            found = seen.stream()
                    .filter(one -> one.name().equalsIgnoreCase(wanted))
                    .toList();
        }
        if (found.size() == 1) {
            return Result.success(found.getFirst());
        }
        return found.isEmpty()
                ? Result.failure(unknown())
                : Result.failure(Error.conflict(
                        "Frequencies.Several",
                        Text.of(tr.t(
                                "controlcore.frequencies.several",
                                "ids",
                                found.stream().map(FrequencyService::shortId).collect(Collectors.joining(", "))))));
    }

    public static String shortId(Frequency one) {
        return one.id().substring(0, Math.min(SHORT_ID, one.id().length()));
    }

    public String line(Frequency one, Translator tr) {
        return tr.t(
                "controlcore.frequencies.line",
                "id",
                shortId(one),
                "name",
                one.name(),
                "owner",
                ownerName(one),
                "kind",
                kind(one, tr));
    }

    public String ownerName(Frequency one) {
        return directory.nameOf(one.owner());
    }

    private static String kind(Frequency one, Translator tr) {
        return tr.t(one.isPublic() ? "controlcore.frequencies.public" : "controlcore.frequencies.private");
    }

    /** Undoes one entry of History. */
    public Result<Void> rollback(String target, String before, Optional<PlayerId> who) {
        if (!mayManage(who)) {
            return forbidden();
        }
        if (before.isEmpty()) {
            return delete(target, who);
        }
        Frequency old = file.readOne(before);
        Result<Frequency> restored = change(now -> {
            Optional<Frequency> there = Optional.ofNullable(now.get(old.id()));
            boolean sameName =
                    there.map(one -> one.name().equalsIgnoreCase(old.name())).orElse(false);
            Optional<Error> refused = there.isEmpty()
                    ? noRoom(now, old.owner(), old.name())
                    : sameName ? Optional.empty() : taken(now, old.owner(), old.name());
            return refused.isPresent()
                    ? Result.failure(refused.get())
                    : Result.success(new Step(old.id(), there, Optional.of(old)));
        });
        return restored.isFailure() ? Result.failure(restored.error()) : Result.success();
    }

    public String what(String target, Translator tr) {
        Frequency one = state().get(target);
        return tr.t("controlcore.history.what.frequency", "name", one == null ? target : one.name());
    }

    public String shown(String value, Translator tr) {
        if (value.isEmpty()) {
            return tr.t("controlcore.history.value.no_frequency");
        }
        Frequency one = file.readOne(value);
        return tr.t(
                "controlcore.history.value.frequency",
                "name",
                one.name(),
                "owner",
                ownerName(one),
                "kind",
                kind(one, tr));
    }

    private record Step(String id, Optional<Frequency> before, Optional<Frequency> after) {}

    private Result<Frequency> edit(
            String id,
            Optional<PlayerId> who,
            java.util.function.BiFunction<Map<String, Frequency>, Frequency, Result<Frequency>> edit) {
        return change(now -> owned(now, id, who)
                .flatMap(one ->
                        edit.apply(now, one).map(next -> new Step(one.id(), Optional.of(one), Optional.of(next)))));
    }

    private Result<Frequency> owned(Map<String, Frequency> now, String id, Optional<PlayerId> who) {
        Frequency one = now.get(Guard.notNull(id, "id"));
        if (one == null || !sees(who, one)) {
            return Result.failure(unknown());
        }
        return mayAskAbout(one.owner(), who) ? Result.success(one) : forbidden();
    }

    private Result<Frequency> change(Function<Map<String, Frequency>, Result<Step>> work) {
        return HeldChanges.during(() -> changeNow(work));
    }

    private synchronized Result<Frequency> changeNow(Function<Map<String, Frequency>, Result<Step>> work) {
        Map<String, Frequency> now = state();
        if (broken || retryAt != null) {
            return Result.failure(Error.unavailable(
                    "Frequencies.Unreadable",
                    Text.key(
                                    "controlcore.errors.frequencies.unreadable",
                                    "{file} could not be read, so frequencies can't be changed. Try again in a moment. If it stays, repair it and restart.")
                            .with("file", file.path().getFileName().toString())));
        }
        Result<Step> planned = work.apply(now);
        if (planned.isFailure()) {
            return Result.failure(planned.error());
        }
        Step step = planned.value();
        if (!step.before().equals(step.after())) {
            Map<String, Frequency> next = new LinkedHashMap<>(now);
            step.after().ifPresentOrElse(one -> next.put(step.id(), one), () -> next.remove(step.id()));
            Result<Void> saved = save().write(file.write(List.copyOf(next.values())));
            if (saved.isFailure()) {
                return Result.failure(saved.error());
            }
            state = ordered(List.copyOf(next.values()));
            history.record(
                    Kind.FREQUENCY,
                    step.id(),
                    step.before().map(file::writeOne).orElse(""),
                    step.after().map(file::writeOne).orElse(""),
                    false);
            HeldChanges.send(() -> publisher.publish(new FrequencyChanged(step.id())));
        }
        return Result.success(step.after().orElse(null));
    }

    private Map<String, Frequency> state() {
        Map<String, Frequency> now = state;
        return now != null && !dueAgain() ? now : HeldChanges.during(this::load);
    }

    private boolean dueAgain() {
        Instant again = retryAt;
        return again != null && !clock.now().isBefore(again);
    }

    private synchronized Map<String, Frequency> load() {
        if (state == null || dueAgain()) {
            boolean again = state != null;
            state = read();
            if (again) {
                state.keySet().forEach(id -> HeldChanges.send(() -> publisher.publish(new FrequencyChanged(id))));
            }
        }
        return state;
    }

    private Map<String, Frequency> read() {
        // Asked first: the save gives a file up until the next start once it could not open it.
        if (files.read(file.path()) instanceof Stored.Unopened) {
            retryAt = clock.now().plus(RETRY);
            return Map.of();
        }
        retryAt = null;
        Optional<String> json = save().read();
        try {
            return ordered(json.map(file::read).orElse(List.of()));
        } catch (RuntimeException e) {
            broken = true;
            log.error(
                    "Could not understand " + file.path() + ", so no frequency works until it is repaired ("
                            + e.getClass().getSimpleName() + ")",
                    null);
            return Map.of();
        }
    }

    private static Map<String, Frequency> ordered(List<Frequency> frequencies) {
        Map<String, Frequency> ordered = new LinkedHashMap<>();
        frequencies.stream()
                .sorted(Comparator.comparing(Frequency::created).thenComparing(Frequency::id))
                .forEach(one -> ordered.put(one.id(), one));
        return ordered;
    }

    private static Optional<Error> noRoom(Map<String, Frequency> now, PlayerId owner, String name) {
        if (now.values().stream().filter(one -> one.owner().equals(owner)).count() >= MOST_EACH) {
            return Optional.of(Error.conflict(
                    "Frequencies.Limit",
                    Text.key("controlcore.errors.frequencies.limit", "No more frequencies: the limit is {limit}.")
                            .with("limit", MOST_EACH)));
        }
        return taken(now, owner, name);
    }

    private static Optional<Error> taken(Map<String, Frequency> now, PlayerId owner, String name) {
        return now.values().stream()
                        .anyMatch(one -> one.owner().equals(owner) && one.name().equalsIgnoreCase(name.strip()))
                ? Optional.of(Error.conflict(
                        "Frequencies.NameTaken",
                        Text.key(
                                "controlcore.errors.frequencies.name_taken",
                                "There is already a frequency of this owner with that name.")))
                : Optional.empty();
    }

    private static Optional<Error> badName(String name) {
        return name != null && !name.isBlank() && name.strip().length() <= Frequency.MAX_NAME && Names.plain(name)
                ? Optional.empty()
                : Optional.of(Error.validation(
                        "Frequencies.BadName",
                        Text.key(
                                        "controlcore.errors.frequencies.bad_name",
                                        "A frequency's name needs 1 to {max} letters, with no line breaks or hidden characters.")
                                .with("max", Frequency.MAX_NAME)));
    }

    private static Error unknown() {
        return Error.notFound(
                "Frequencies.Unknown",
                Text.key("controlcore.errors.frequencies.unknown", "There is no such frequency."));
    }

    private static <T> Result<T> forbidden() {
        return Result.failure(Error.forbidden(
                "Frequencies.Forbidden",
                Text.key("controlcore.errors.frequencies.forbidden", "You aren't allowed to change this frequency.")));
    }

    private Save save() {
        return saves.file("controlcore", file.path(), SaveFormat.version(VERSION));
    }
}
