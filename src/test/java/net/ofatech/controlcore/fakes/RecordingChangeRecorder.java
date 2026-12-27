package net.ofatech.controlcore.fakes;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Source;

/** A ChangeRecorder for tests: every recorded entry is kept in {@link #records}. */
public final class RecordingChangeRecorder implements ChangeRecorder {

    public final List<ChangeRecord> records = new CopyOnWriteArrayList<>();

    @Override
    public void record(Kind kind, String target, String oldValue, String newValue, boolean restart) {
        records.add(new ChangeRecord(
                0,
                Instant.EPOCH,
                Actor.MOD,
                Source.AUTOMATION,
                kind,
                target,
                oldValue,
                newValue,
                restart,
                0,
                Optional.empty()));
    }
}
