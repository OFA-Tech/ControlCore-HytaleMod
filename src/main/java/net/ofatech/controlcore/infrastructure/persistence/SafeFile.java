package net.ofatech.controlcore.infrastructure.persistence;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class SafeFile {

    private static final Set<Path> FAILED = ConcurrentHashMap.newKeySet();

    private SafeFile() {}

    /** Files whose last write failed. */
    public static List<Path> unsaved() {
        return FAILED.stream().sorted().toList();
    }

    static void failed(Path file) {
        FAILED.add(file);
    }

    static void written(Path file) {
        FAILED.remove(file);
    }

    static void write(Path file, Body body) throws IOException {
        boolean done = false;
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(temporary)) {
                body.writeTo(writer);
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            done = true;
        } finally {
            if (done) {
                written(file);
            } else {
                failed(file);
            }
        }
    }

    static Path moveAside(Path file) throws IOException {
        Path broken = file.resolveSibling(file.getFileName() + ".broken-" + System.currentTimeMillis());
        Files.move(file, broken);
        return broken;
    }

    interface Body {
        void writeTo(Writer writer) throws IOException;
    }
}
