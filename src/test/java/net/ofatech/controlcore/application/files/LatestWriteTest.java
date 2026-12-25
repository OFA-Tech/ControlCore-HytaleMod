package net.ofatech.controlcore.application.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.fakes.FakeClock;
import net.ofatech.controlcore.fakes.FakeScheduler;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class LatestWriteTest {

    @Test
    void aThreadThatCannotStartIsTriedAgain() {
        List<String> disk = new CopyOnWriteArrayList<>();
        FakeScheduler scheduler = new FakeScheduler();
        FakeClock clock = new FakeClock();
        LatestWrite<String> file = new LatestWrite<>(disk::add, scheduler, clock, new RecordingLog());
        scheduler.apartThrows = new OutOfMemoryError("no thread");

        assertThatThrownBy(() -> file.later("x")).isInstanceOf(OutOfMemoryError.class);
        clock.now = clock.now.plus(Duration.ofHours(1));
        file.retry();

        assertThat(disk).containsExactly("x");
    }

    @Test
    void aNewerValueWaitsForTheWriteInProgress() throws Exception {
        List<String> disk = new CopyOnWriteArrayList<>();
        CountDownLatch slow = new CountDownLatch(1);
        CountDownLatch writing = new CountDownLatch(1);
        FakeScheduler scheduler = new FakeScheduler();
        scheduler.apartOnThreads = true;
        LatestWrite<String> file = new LatestWrite<>(
                value -> {
                    if (value.equals("old")) {
                        writing.countDown();
                        try {
                            slow.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                    }
                    disk.add(value);
                    return true;
                },
                scheduler,
                new FakeClock(),
                new RecordingLog());

        file.later("old");
        assertThat(writing.await(5, TimeUnit.SECONDS)).isTrue();
        file.later("new");
        scheduler.threads.getLast().join(Duration.ofMillis(200));
        slow.countDown();
        for (Thread thread : scheduler.threads) {
            thread.join(Duration.ofSeconds(10));
        }

        assertThat(disk).containsExactly("old", "new");
    }
}
