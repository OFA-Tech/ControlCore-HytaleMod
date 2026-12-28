package net.ofatech.controlcore.fakes;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore;

public final class FakeChangeLogStore implements ChangeLogStore {

    public final List<ChangeRecord> records = new CopyOnWriteArrayList<>();

    public int flushes;

    @Override
    public void flush() {
        flushes++;
    }

    @Override
    public List<ChangeRecord> since(Instant from) {
        return records.stream().filter(record -> !record.at().isBefore(from)).toList();
    }

    @Override
    public void append(ChangeRecord record) {
        records.add(record);
    }

    @Override
    public void deleteBefore(Instant before) {
        records.removeIf(record -> record.at().isBefore(before));
    }

    @Override
    public Removed deleteRecordsBefore(Instant before) {
        List<ChangeRecord> old =
                records.stream().filter(record -> record.at().isBefore(before)).toList();
        records.removeAll(old);
        return new Removed(old.size(), (int)
                old.stream().filter(record -> record.mod().isPresent()).count());
    }
}
