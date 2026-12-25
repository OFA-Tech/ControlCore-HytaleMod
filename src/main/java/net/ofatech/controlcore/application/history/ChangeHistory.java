package net.ofatech.controlcore.application.history;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.event.ChangeRecorded;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.history.ModEntry;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore.Removed;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ChangeRecorder.class)
public final class ChangeHistory implements ChangeRecorder {

    static final int KEPT_IN_MEMORY = 5000;
    /** Mods' entries have their own room, so they never push ours out. */
    static final int MODS_KEPT = 1000;

    static final int KEPT_PER_MOD = 200;
    static final int PER_MINUTE = 30;

    private final ChangeLogStore store;
    private final Clock clock;
    private final EventPublisher publisher;
    private final Deque<ChangeRecord> records = new ArrayDeque<>();
    private final Map<String, Integer> perMod = new HashMap<>();
    private final Map<String, Deque<Instant>> lately = new HashMap<>();
    private final ThreadLocal<Boolean> telling = ThreadLocal.withInitial(() -> false);
    private int ours;
    private int ofMods;
    private long lastId;
    private int keepDays = HistoryModule.DEFAULT_DAYS;

    public ChangeHistory(ChangeLogStore store, Clock clock, EventPublisher publisher) {
        this.store = store;
        this.clock = clock;
        this.publisher = publisher;
    }

    public synchronized void load(int days) {
        keepDays = days;
        records.clear();
        perMod.clear();
        ours = 0;
        ofMods = 0;
        Instant from = cutoff();
        store.deleteBefore(from);
        for (ChangeRecord record : store.since(from)) {
            add(record);
            lastId = Math.max(lastId, record.id());
        }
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

    /**
     * Writes down what another mod did. The caller has checked the values. While listeners are told about such an entry,
     * that thread may not record another, so a listener can't go round for ever.
     */
    public Result<Long> recordFromMod(Actor actor, String target, String oldValue, String newValue, ModEntry entry) {
        if (telling.get()) {
            return Result.failure(Error.conflict(
                    "History.Loop",
                    Text.key(
                            "controlcore.errors.history.loop",
                            "A mod can't record while being told about a mod's entry.")));
        }
        ChangeRecord record;
        synchronized (this) {
            Instant now = clock.now();
            Deque<Instant> recent = lately.computeIfAbsent(entry.modId(), id -> new ArrayDeque<>());
            recent.removeIf(at -> !at.isAfter(now.minus(Duration.ofMinutes(1))));
            if (recent.size() >= PER_MINUTE) {
                return Result.failure(Error.conflict(
                        "History.TooMany",
                        Text.key("controlcore.errors.history.too_many", "{mod} records too often. Try again later.")
                                .with("mod", entry.modId())));
            }
            recent.add(now);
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
        HeldChanges.send(() -> {
            boolean before = telling.get();
            telling.set(true);
            try {
                publisher.publish(new ChangeRecorded(record));
            } finally {
                telling.set(before);
            }
        });
        return Result.success(record.id());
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
