package net.ofatech.controlcore.domain.ports.config;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** The files mods save to. Failures are logged here; callers only learn that something did not work. */
public interface SaveFiles {

    Stored read(Path file);

    /** Replaces the file in one go, so a failure leaves the old one. */
    boolean write(Path file, String text);

    /** Lists the file with the failed writes until one works, without writing anything. */
    void notMade(Path file);

    /** Keeps a copy next to the file, without replacing an earlier copy. */
    boolean copy(Path file, int version);

    /**
     * Writes the text to a new copy beside the file, named for {@code label}, and keeps the newest {@code kept} of those.
     * A text equal to the newest copy is not written again.
     */
    boolean keep(Path file, String label, String text, int kept);

    /** Renames the file and returns where it went, or empty if it is still in place. */
    Optional<String> moveAside(Path file);

    /** The copies {@link #copy} made of the file. */
    List<Copy> copies(Path file);

    boolean delete(Path copy);

    record Copy(Path path, int version) {}

    sealed interface Stored {

        record Missing() implements Stored {}

        record Content(String text) implements Stored {}

        /** The bytes are not text. */
        record Damaged() implements Stored {}

        record Unopened() implements Stored {}
    }
}
