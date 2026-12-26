package net.ofatech.controlcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * The three Hytale adapters of an undo cannot run without a server, so what they must do is pinned in their source:
 * a test that only reads the code, standing in for the rows of docs/in-game-checks.md (157 to 161).
 */
class WorldUndoAdaptersSourceTest {

    private static final Path ROOT =
            Path.of("src/main/java/net/ofatech/controlcore/infrastructure/platforms/hytale/player");

    private static String source(String file) throws IOException {
        return Files.readString(ROOT.resolve(file)).replaceAll("\\s+", " ");
    }

    @Test
    void aSpawnIsOnlyPutBackWhileTheWorldsOwnProviderIsStillWhatTheEntryMadeIt() throws IOException {
        String spawns = source("HytaleSpawns.java");
        int restore = spawns.indexOf("public CompletableFuture<Restored> restore(");
        int compare =
                spawns.indexOf("if (!providerText(config).equals(expectedNow)) { return Restored.CHANGED; }", restore);
        int write = spawns.indexOf("config.setSpawnProvider(provider);", restore);
        assertThat(restore).isNotNegative();
        assertThat(compare).as("the comparison is in restore").isGreaterThan(restore);
        assertThat(write).as("and comes before the write").isGreaterThan(compare);
        assertThat(spawns.indexOf("config.markChanged();", write)).isGreaterThan(write);
    }

    @Test
    void theSavedWeatherIsPutBackFromTheSavedPartAndTheForcedFromTheForcedPart() throws IOException {
        String weathers = source("HytaleWorldWeathers.java");
        assertThat(weathers)
                .contains("resource.setForcedWeather(old.forced().isEmpty() ? null : old.forced());")
                .contains("world.getWorldConfig().setForcedWeather(old.saved().isEmpty() ? null : old.saved());")
                .contains("!now.forced().equals(expectedNow.forced()) || !now.saved().equals(expectedNow.saved())");
    }

    @Test
    void aWarpIsPutBackThroughTheSwapThatPreparesFirstAndChangesLast() throws IOException {
        String warps = source("HytaleWarps.java");
        assertThat(warps).contains("return WarpSwap.swap(TABLE, expectedNow, old, log);");
    }
}
