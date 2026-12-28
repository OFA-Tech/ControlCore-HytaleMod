package net.ofatech.controlcore.domain.ports.config;

import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.domain.result.Result;

/** Snapshot files that leave the server or come from another one. */
public interface SnapshotTemplates {

    /** A file read from the imports folder, and how many of its entries this version does not know. */
    record Read(Snapshot content, int unknown) {}

    /** Writes {@code content} into the exports folder and returns the file's name. */
    Result<String> write(Snapshot content);

    /** Reads and checks a whole file of the imports folder; {@code name} is its name, never a path. */
    Result<Read> read(String name);
}
