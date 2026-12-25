package net.ofatech.controlcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** What no test without the game would notice: calls that throw or freeze on a real server. */
class HytaleCallsTest {

    private static final Pattern WORLD_TASK =
            Pattern.compile("(?i)world(\\(\\))?\\s*(\\.\\s*execute\\s*\\(|::\\s*execute)");

    @Test
    void onlyWorldTasksHandsWorkToAWorld() throws IOException {
        assertThat(sources())
                .filteredOn(source -> !source.getKey().equals("WorldTasks.java"))
                .filteredOn(source -> WORLD_TASK.matcher(source.getValue()).find())
                .extracting(Map.Entry::getKey)
                .isEmpty();
    }

    @Test
    void thePluginManagerIsOnlyAskedByTheSnapshotAndAtSetup() throws IOException {
        Map<String, Long> asked = new LinkedHashMap<>();
        for (var source : sources()) {
            long calls = Pattern.compile("PluginManager\\s*\\.\\s*get\\(")
                    .matcher(source.getValue())
                    .results()
                    .count();
            if (calls > 0) {
                asked.put(source.getKey(), calls);
            }
        }

        // HytaleModCatalog's one call is the snapshot's read; HytaleModLookup is only used at setup.
        assertThat(asked).containsOnly(Map.entry("HytaleModCatalog.java", 1L), Map.entry("HytaleModLookup.java", 1L));
    }

    private static java.util.Set<Map.Entry<String, String>> sources() throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file :
                    files.filter(path -> path.toString().endsWith(".java")).toList()) {
                sources.put(file.getFileName().toString(), Files.readString(file));
            }
        }
        return sources.entrySet();
    }
}
