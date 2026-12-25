package net.ofatech.controlcore.infrastructure.platforms.hytale.mods;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PluginSnapshotTest {

    private final Map<String, String> loaded = new HashMap<>(Map.of("a", "first"));
    private final AtomicInteger reads = new AtomicInteger();
    private final PluginSnapshot<String> snapshot = new PluginSnapshot<>(() -> {
        reads.incrementAndGet();
        return loaded;
    });

    @Test
    void askingNeverReadsAndAPluginBeingSetUpIsKnownAtOnce() {
        snapshot.renew();
        snapshot.add("b", "new");

        assertThat(snapshot.get()).containsOnlyKeys("a", "b");
        assertThat(reads).hasValue(1);
    }

    @Test
    void theNextReadingDropsWhatIsGoneButNotWhatItWasTooEarlyToSee() {
        snapshot.renew();
        snapshot.add("b", "new");
        loaded.remove("a");

        snapshot.renew();
        assertThat(snapshot.get()).containsOnlyKeys("b");

        loaded.put("b", "new");
        snapshot.renew();
        loaded.remove("b");
        snapshot.renew();
        assertThat(snapshot.get()).isEmpty();
    }
}
