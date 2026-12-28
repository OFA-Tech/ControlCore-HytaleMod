package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class LayoutIdsTest {

    private static final Path LOOKS = Path.of("src/main/resources/looks");
    private static final Pattern ELEMENT = Pattern.compile("(?m)^\\s*[$\\w.@]+\\s+#(\\w+)\\s*\\{");

    @Test
    void everyElementIdIsUsedOncePerLayout() throws IOException {
        List<String> duplicates = new ArrayList<>();
        // The shared layouts and every look's own copies.
        try (Stream<Path> files = Files.walk(LOOKS)) {
            for (Path file : files.filter(path ->
                            path.toString().endsWith(".ui") && path.getParent().endsWith("layouts"))
                    .toList()) {
                Set<String> seen = new HashSet<>();
                Matcher matcher = ELEMENT.matcher(Files.readString(file));
                while (matcher.find()) {
                    if (!seen.add(matcher.group(1))) {
                        duplicates.add(LOOKS.relativize(file) + " #" + matcher.group(1));
                    }
                }
            }
        }

        assertThat(duplicates).isEmpty();
    }
}
