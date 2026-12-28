package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** The shared layouts and every look's own copy of one. */
final class Layouts {

    private Layouts() {}

    static List<Path> all() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/looks"))) {
            return files.filter(path ->
                            path.toString().endsWith(".ui") && path.getParent().endsWith("layouts"))
                    .sorted()
                    .toList();
        }
    }
}
