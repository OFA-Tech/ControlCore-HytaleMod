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
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;
import net.ofatech.controlcore.domain.model.moderation.StaffNote;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.ModerationStore;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Everything moderation keeps in its own file: today the staff notes. One place decides who may read or write them,
 * how long they stay and how a player's data is erased.
 */
@AutoService(ModerationApi.class)
public final class ModerationService implements ModerationApi {

    static final int NOTE_LENGTH = 500;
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
    private final Optional<PlayerId> who;
    private final Shared shared;

    /** What every {@code actingFor} view shares: the loaded file. */
    private static final class Shared {
        // Players whose expired notes may still be in a kept copy of the file.
        private final Set<PlayerId> uncleared = new HashSet<>();
        private ModerationData loaded;
    }

    public ModerationService(
            ModerationStore store,
            PlayerRights rights,
            PlayerDirectory directory,
            PlayerData data,
            ChangeHistory history,
            Clock clock) {
        this(store, rights, directory, data, history, clock, Optional.empty(), new Shared());
    }

    private ModerationService(
            ModerationStore store,
            PlayerRights rights,
            PlayerDirectory directory,
            PlayerData data,
            ChangeHistory history,
            Clock clock,
            Optional<PlayerId> who,
            Shared shared) {
        this.store = store;
        this.rights = rights;
        this.directory = directory;
        this.data = data;
        this.history = history;
        this.clock = clock;
        this.who = who;
        this.shared = shared;
    }

    @Override
    public ModerationApi actingFor(PlayerId staff) {
        return new ModerationService(
                store,
                rights,
                directory,
                data,
                history,
                clock,
                Optional.of(Objects.requireNonNull(staff, "staff")),
                shared);
    }

    /** The same calls for the screen and the commands, which already know who asks. */
    ModerationService forViewer(Optional<PlayerId> viewer) {
        return new ModerationService(store, rights, directory, data, history, clock, viewer, shared);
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
            if (!save(new ModerationData(next))) {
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
            removed = stored.notes().size() - kept.size();
            // Saved even when nothing was removed: a hand edit may hold what memory does not. The save keeps that
            // edit as a copy, so the copies are cleared after it.
            if (!save(new ModerationData(kept)) || !store.deleteCopies(Set.of(player))) {
                return Result.failure(notSaved());
            }
        }
        history.record(Kind.PLAYER, PlayerChange.FORGET.target(player, directory.nameOf(player)), "", ERASED, false);
        return Result.success(removed);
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
        if (alive.size() != shared.loaded.notes().size()) {
            shared.loaded.notes().stream()
                    .filter(note -> expired(note, now))
                    .forEach(note -> shared.uncleared.add(note.player()));
            ModerationData trimmed = new ModerationData(alive);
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
