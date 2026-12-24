package net.ofatech.controlcore.domain.ports.config;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** What went wrong with ControlCore's own files since the server started. */
@FunctionalInterface
public interface OwnFiles {

    List<Problem> problems();

    /**
     * One file with a problem.
     *
     * @param file the file
     * @param keptAs where the damaged file was moved before starting empty, or empty if the file could not be opened and
     *     changes to it are not kept
     */
    record Problem(Path file, Optional<Path> keptAs) {}
}
