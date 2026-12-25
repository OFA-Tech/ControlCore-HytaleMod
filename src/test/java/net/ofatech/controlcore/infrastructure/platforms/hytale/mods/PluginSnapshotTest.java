package net.ofatech.controlcore.infrastructure.platforms.hytale.mods;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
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
    void theNextReadingSettlesEverythingAddedBeforeItEvenIfItIsGone() {
        snapshot.renew();
        snapshot.add("b", "failed");
        loaded.remove("a");

        snapshot.renew();

        assertThat(snapshot.get()).isEmpty();
    }

    @Test
    void whatIsAddedWhileItReadsIsKeptAndNothingIsMissingMeanwhile() {
        AtomicReference<PluginSnapshot<String>> reading = new AtomicReference<>();
        List<Set<String>> seenMeanwhile = new ArrayList<>();
        reading.set(new PluginSnapshot<>(() -> {
            if (reading.get() != null && seenMeanwhile.size() < 1) {
                reading.get().add("late", "new");
                seenMeanwhile.add(Set.copyOf(reading.get().get().keySet()));
            }
            return new HashMap<>(loaded);
        }));
        reading.get().add("early", "new");
        loaded.put("early", "new");

        reading.get().renew();

        assertThat(seenMeanwhile).containsExactly(Set.of("early", "late"));
        assertThat(reading.get().get()).containsOnlyKeys("a", "early", "late");
    }

    @Test
    void askingDoesNotWaitForAReadingThatIsStuck() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        PluginSnapshot<String> stuck = new PluginSnapshot<>(() -> {
            entered.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return loaded;
        });
        stuck.add("b", "new");
        Thread reading = new Thread(stuck::renew);
        reading.start();
        try {
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

            assertThat(CompletableFuture.supplyAsync(stuck::get).get(2, TimeUnit.SECONDS))
                    .containsOnlyKeys("b");
        } finally {
            release.countDown();
            reading.join(5000);
        }
    }

    @Test
    void aPluginAddedAgainUnderTheSameIdWhileItReadsIsKept() {
        AtomicReference<PluginSnapshot<String>> reading = new AtomicReference<>();
        reading.set(new PluginSnapshot<>(() -> {
            reading.get().add("b", "second");
            return new HashMap<>();
        }));
        reading.get().add("b", "first");

        reading.get().renew();

        assertThat(reading.get().get()).containsEntry("b", "second");
    }
}
