package net.ofatech.controlcore.domain.ports.config;

import java.time.Instant;
import java.util.List;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;

public interface ChangeLogStore {

    List<ChangeRecord> since(Instant from);

    void append(ChangeRecord record);

    /** Writes what an earlier failure left waiting. */
    default void flush() {}

    void deleteBefore(Instant before);

    Removed deleteRecordsBefore(Instant before);

    /** How many records went, and how many of them a mod had recorded. */
    record Removed(int all, int ofMods) {}
}
