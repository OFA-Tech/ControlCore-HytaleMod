package net.ofatech.controlcore.application.history;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.domain.event.ChangeRecorded;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.history.ModEntry;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore.Removed;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ChangeRecorder.class)
public final class ChangeHistory implements ChangeRecorder {

    static final int KEPT_IN_MEMORY = 5000;
    /** Mods' entries have their own room, so they never push ours out. */
    static final int MODS_KEPT = 1000;

    static final int KEPT_PER_MOD = 200;
    static final int PER_MINUTE = 30;
    static final int PER_DAY = 2000;

    private final ChangeLogStore store;
    private final Clock clock;
    private final EventPublisher publisher;
    private final Log log;
    private final Deque<ChangeRecord> records = new ArrayDeque<>();
    private final Map<String, Integer> perMod = new HashMap<>();
    private final Map<String, Deque<Instant>> lately = new HashMap<>();
    private final Map<String, Day> daily = new HashMap<>();
    private final Map<String, HistoryApi.UndoHandler> undoers = new ConcurrentHashMap<>();
    private final ThreadLocal<Boolean> telling = ThreadLocal.withInitial(() -> false);
    private int ours;
    private int ofMods;
    private long lastId;
    private int keepDays = HistoryModule.DEFAULT_DAYS;

    public ChangeHistory(ChangeLogStore store, Clock clock, EventPublisher publisher, Log log) {
        this.log = log;
        this.store = store;
        this.clock = clock;
        this.publisher = publisher;
    }

    public synchronized void load(int days) {
        keepDays = days;
        records.clear();
        perMod.clear();
        daily.clear();
        LocalDate today = day(clock.now());
        ours = 0;
        ofMods = 0;
        Instant from = cutoff();
        store.deleteBefore(from);
        for (ChangeRecord record : store.since(from)) {
            add(record);
            lastId = Math.max(lastId, record.id());
            // Counted from every line read, also those the list no longer has room for.
            if (record.mod().isPresent() && !day(record.at()).isBefore(today)) {
                countDay(record.mod().get().modId().toLowerCase(Locale.ROOT), today);
            }
        }
    }

    synchronized void flush() {
        store.flush();
    }

    public synchronized void keepDays(int days) {
        keepDays = days;
        Instant from = cutoff();
        forgetBefore(from);
        store.deleteBefore(from);
    }

    @Override
    public void record(Kind kind, String target, String oldValue, String newValue, boolean restart) {
        String before = oldValue == null ? "" : oldValue;
        String after = newValue == null ? "" : newValue;
        if (before.equals(after)) {
            return;
        }
        ChangeContext.Attribution by = ChangeContext.current();
        ChangeRecord record;
        synchronized (this) {
            record = new ChangeRecord(
                    ++lastId, clock.now(), by.actor(), by.source(), kind, target, before, after, restart, by.undoes());
            add(record);
            store.append(record);
        }
        // Outside every lock: listeners are other mods' code.
        HeldChanges.send(() -> publisher.publish(new ChangeRecorded(record)));
    }

    private record Day(LocalDate on, int recorded) {}

    /**
     * Counts a call against the mod's minute, whether it is refused later or not, and says why it may not record now.
     *
     * @param modId an installed mod, so the counts stay as few as the mods
     */
    public synchronized Optional<Error> admit(String modId) {
        String mod = modId.toLowerCase(Locale.ROOT);
        Instant now = clock.now();
        Deque<Instant> recent = lately.computeIfAbsent(mod, id -> new ArrayDeque<>());
        // A time in the future is from before the clock was set back.
        recent.removeIf(at -> at.isAfter(now) || !at.isAfter(now.minus(Duration.ofMinutes(1))));
        boolean often = recent.size() >= PER_MINUTE;
        if (!often) {
            recent.add(now);
        }
        if (telling.get()) {
            return Optional.of(Error.conflict(
                    "History.Loop",
                    Text.key(
                            "controlcore.errors.history.loop",
                            "A mod can't record while being told about a mod's entry.")));
        }
        if (often || recorded(mod, now) >= PER_DAY) {
            return Optional.of(Error.conflict(
                    "History.TooMany",
                    Text.key("controlcore.errors.history.too_many", "{mod} records too often. Try again later.")
                            .with("mod", modId)));
        }
        return Optional.empty();
    }

    private int recorded(String mod, Instant now) {
        Day day = daily.get(mod);
        // An earlier date than the count's is a clock set back, not a new day.
        return day != null && !day.on().isBefore(day(now)) ? day.recorded() : 0;
    }

    private int countDay(String mod, LocalDate on) {
        return daily.merge(
                        mod,
                        new Day(on, 1),
                        (had, one) -> on.isAfter(had.on()) ? one : new Day(had.on(), had.recorded() + 1))
                .recorded();
    }

    private static LocalDate day(Instant at) {
        return LocalDate.ofInstant(at, ZoneOffset.UTC);
    }

    /** Writes down what another mod did. The caller has asked {@link #admit} and checked the values. */
    public long recordFromMod(Actor actor, String target, String oldValue, String newValue, ModEntry entry) {
        ChangeRecord record;
        synchronized (this) {
            Instant now = clock.now();
            String mod = entry.modId().toLowerCase(Locale.ROOT);
            if (countDay(mod, day(now)) == PER_DAY) {
                log.warn(entry.modId() + " reached " + PER_DAY + " History entries today and can record no more.");
            }
            record = new ChangeRecord(
                    ++lastId,
                    now,
                    actor,
                    ChangeRecord.Source.API,
                    Kind.MOD_ACTION,
                    target,
                    oldValue,
                    newValue,
                    false,
                    0,
                    Optional.of(entry));
            add(record);
            store.append(record);
        }
        tell(record);
        return record.id();
    }

    public Subscription onRollback(String modId, HistoryApi.UndoHandler handler) {
        String mod = modId.toLowerCase(Locale.ROOT);
        // Wrapped, so closing an older registration of the same handler leaves the newer one.
        HistoryApi.UndoHandler own = handler::undo;
        undoers.put(mod, own);
        return () -> undoers.remove(mod, own);
    }

    Optional<HistoryApi.UndoHandler> undoer(String modId) {
        return Optional.ofNullable(undoers.get(modId.toLowerCase(Locale.ROOT)));
    }

    /** Asks the mod to undo. Its code runs with no lock held, and whatever goes wrong there stays there. */
    Result<?> ask(HistoryApi.UndoHandler handler, String modId, HistoryApi.UndoRequest request) {
        try {
            Result<?> answer = handler.undo(request);
            if (answer != null) {
                return answer;
            }
            log.warn(modId + " answered nothing when asked to undo change #" + request.id() + ".");
        } catch (Throwable e) {
            Failures.throwIfFatal(e);
            log.error(modId + " failed to undo change #" + request.id(), Failures.withoutText(e));
        }
        return Result.failure(Error.unavailable(
                "History.UndoFailed",
                Text.key("controlcore.errors.history.undo_failed", "{mod} could not undo that change.")
                        .with("mod", modId)));
    }

    /** Writes down that a mod's entry was undone. */
    void recordUndo(Actor actor, ChangeRecord undone) {
        ModEntry entry = undone.mod().orElseThrow();
        ChangeRecord record;
        synchronized (this) {
            record = new ChangeRecord(
                    ++lastId,
                    clock.now(),
                    actor,
                    ChangeRecord.Source.ROLLBACK,
                    Kind.MOD_ACTION,
                    undone.target(),
                    undone.newValue(),
                    undone.oldValue(),
                    false,
                    undone.id(),
                    Optional.of(new ModEntry(entry.modId(), entry.what(), entry.adminOnly())));
            add(record);
            store.append(record);
        }
        tell(record);
    }

    private void tell(ChangeRecord record) {
        HeldChanges.send(() -> {
            boolean before = telling.get();
            telling.set(true);
            try {
                publisher.publish(new ChangeRecorded(record));
            } finally {
                telling.set(before);
            }
        });
    }

    public synchronized Removed clearBefore(Instant before) {
        forgetBefore(before);
        return store.deleteRecordsBefore(before);
    }

    public synchronized List<ChangeRecord> newestFirst() {
        return List.copyOf(records);
    }

    public synchronized Set<String> targets() {
        Set<String> targets = new HashSet<>();
        records.forEach(record -> targets.add(record.target()));
        return targets;
    }

    public synchronized long newestId() {
        return records.isEmpty() ? 0 : records.getFirst().id();
    }

    public synchronized Optional<ChangeRecord> find(long id) {
        return records.stream().filter(record -> record.id() == id).findFirst();
    }

    public synchronized List<ChangeRecord> of(Kind kind, String target) {
        List<ChangeRecord> found = new ArrayList<>();
        for (ChangeRecord record : records) {
            if (record.kind() == kind && record.target().equals(target)) {
                found.add(record);
            }
        }
        return found;
    }

    public synchronized boolean rolledBack(long id) {
        return records.stream().anyMatch(record -> record.undoes() == id);
    }

    public synchronized Set<Long> rolledBackIds() {
        Set<Long> ids = new HashSet<>();
        records.forEach(record -> ids.add(record.undoes()));
        return ids;
    }

    public synchronized int size() {
        return records.size();
    }

    private Instant cutoff() {
        return clock.now().minus(Duration.ofDays(keepDays));
    }

    private void add(ChangeRecord record) {
        records.addFirst(record);
        count(record, 1);
        if (record.mod().isEmpty()) {
            if (ours > KEPT_IN_MEMORY) {
                dropOldest(old -> old.mod().isEmpty());
            }
            return;
        }
        String mod = record.mod().get().modId();
        if (perMod.get(mod) > KEPT_PER_MOD) {
            dropOldest(old -> old.mod().map(entry -> entry.modId().equals(mod)).orElse(false));
        }
        if (ofMods > MODS_KEPT) {
            dropOldest(old -> old.mod().isPresent());
        }
    }

    private void dropOldest(Predicate<ChangeRecord> which) {
        for (Iterator<ChangeRecord> oldest = records.descendingIterator(); oldest.hasNext(); ) {
            ChangeRecord old = oldest.next();
            if (which.test(old)) {
                oldest.remove();
                count(old, -1);
                return;
            }
        }
    }

    private void forgetBefore(Instant before) {
        records.removeIf(record -> {
            boolean old = record.at().isBefore(before);
            if (old) {
                count(record, -1);
            }
            return old;
        });
    }

    private void count(ChangeRecord record, int by) {
        if (record.mod().isEmpty()) {
            ours += by;
        } else {
            ofMods += by;
            perMod.merge(record.mod().get().modId(), by, Integer::sum);
        }
    }
}
