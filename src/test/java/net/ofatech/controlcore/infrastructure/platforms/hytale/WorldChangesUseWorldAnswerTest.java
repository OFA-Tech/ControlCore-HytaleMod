package net.ofatech.controlcore.infrastructure.platforms.hytale;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The adapters that change a world cannot run without a real world, so this holds their source to the rule that
 * {@link WorldAnswer} keeps: no timer that answers "failed" while the change is running, and no task that checks
 * {@code isDone()} and then starts (the timer can fire between the two).
 */
class WorldChangesUseWorldAnswerTest {

    private static final Path PLAYER =
            Path.of("src/main/java/net/ofatech/controlcore/infrastructure/platforms/hytale/player");

    private static final List<String> ADAPTERS =
            List.of("HytaleSpawns.java", "HytaleWorldTimes.java", "HytaleWorldWeathers.java", "HytalePlayerAdmin.java");

    private static String source(String name) throws IOException {
        return Files.readString(PLAYER.resolve(name));
    }

    @Test
    void noAdapterLetsATimerAnswerWhileItsChangeRuns() throws IOException {
        for (String name : ADAPTERS) {
            assertThat(source(name))
                    .as(name)
                    .doesNotContain("completeOnTimeout")
                    .doesNotContain("done.isDone()");
        }
    }

    @Test
    void everyAdapterHandsItsChangeToTheWorldThroughWorldAnswer() throws IOException {
        for (String name : ADAPTERS) {
            assertThat(source(name)).as(name).contains("WorldAnswer").contains("answer.start()");
        }
    }
}
