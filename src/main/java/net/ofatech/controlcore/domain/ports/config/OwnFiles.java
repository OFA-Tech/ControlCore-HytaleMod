package net.ofatech.controlcore.domain.ports.config;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** What went wrong with ControlCore's own files since the server started. */
@FunctionalInterface
public interface OwnFiles {

    List<Problem> problems();

    /** Files whose last write failed, so what the server holds for them is newer than the disk. */
    default List<Path> unsaved() {
        return List.of();
    }

    /**
     * One file with a problem.
     *
     * @param file the file
     * @param keptAs where the damaged file was moved before starting empty, or empty if the file could not be opened and
     *     changes to it are not kept
     * @param newer set when the file was made by a newer version of ControlCore and is left as it is
     */
    record Problem(Path file, Optional<Path> keptAs, Optional<Newer> newer) {

        public Problem(Path file, Optional<Path> keptAs) {
            this(file, keptAs, Optional.empty());
        }
    }

    /**
     * @param found the save version in the file
     * @param current the newest save version this ControlCore reads
     */
    record Newer(int found, int current) {}
}
