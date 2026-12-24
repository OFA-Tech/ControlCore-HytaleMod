package net.ofatech.controlcore.infrastructure.persistence;

import java.nio.file.Path;
import java.util.Optional;

/** A store of ControlCore that keeps its data in one file. */
public interface OwnFile {

    /** The file, if it could not be opened and changes to it are not kept. */
    Optional<Path> unwritable();
}
