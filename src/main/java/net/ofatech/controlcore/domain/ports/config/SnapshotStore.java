package net.ofatech.controlcore.domain.ports.config;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.snapshot.RefusedSnapshot;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.domain.result.Result;

public interface SnapshotStore {

    List<Snapshot> all();

    Optional<Snapshot> find(String name);

    /**
     * Files that exist but are not loaded and must never be changed (see {@link RefusedSnapshot}).
     *
     * @return one entry per such file, by name
     */
    List<RefusedSnapshot> refused();

    Optional<RefusedSnapshot> refused(String name);

    Result<Snapshot> save(Snapshot snapshot);

    boolean delete(String name);
}
