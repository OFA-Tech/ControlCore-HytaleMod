package net.ofatech.controlcore.infrastructure.persistence;

import java.util.Optional;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;

/** A store of ControlCore that keeps its data in one file. */
public interface OwnFile {

    /** What went wrong with the file, if anything did. */
    Optional<OwnFiles.Problem> problem();
}
