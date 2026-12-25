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
        LatestWrite<String> file = new LatestWrite<>("x", disk::add, scheduler, clock, new RecordingLog());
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
                "x",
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

    private final FakeScheduler scheduler = new FakeScheduler();
    private final FakeClock clock = new FakeClock();
    private final RecordingLog log = new RecordingLog();
    private final List<String> disk = new CopyOnWriteArrayList<>();
    private RuntimeException broken;
    private Error fatal;

    private boolean write(String value) {
        if (broken != null) {
            throw broken;
        }
        if (fatal != null) {
            throw fatal;
        }
        return disk.add(value);
    }

    private LatestWrite<String> file() {
        return new LatestWrite<>("The thing", this::write, scheduler, clock, log);
    }

    private void anHourLater(LatestWrite<String> file) {
        clock.now = clock.now.plus(Duration.ofHours(1));
        file.retry();
    }

    @Test
    void aSaveThatThrowsIsTriedAgainAndDoesNotFloodTheLog() {
        LatestWrite<String> file = file();
        broken = new IllegalStateException("disk");

        file.later("x");
        anHourLater(file);
        assertThat(log.lines).filteredOn(line -> line.startsWith("ERROR")).hasSize(1);

        broken = null;
        anHourLater(file);
        assertThat(disk).containsExactly("x");
    }

    @Test
    void aFatalSaveIsPassedOnAndStillTriedAgain() {
        LatestWrite<String> file = file();
        fatal = new OutOfMemoryError("heap");

        assertThatThrownBy(() -> file.later("x")).isSameAs(fatal);
        fatal = null;
        anHourLater(file);

        assertThat(disk).containsExactly("x");
    }

    @Test
    void aFatalSaveOnItsOwnThreadIsMarkedUnsaved() {
        scheduler.holdApart = true;
        LatestWrite<String> file = file();
        file.later("x");
        fatal = new OutOfMemoryError("heap");

        assertThatThrownBy(file::flush).isSameAs(fatal);

        assertThat(file.unsaved()).isTrue();
    }

    @Test
    void aThrowingSaveNowAnswersNo() {
        broken = new IllegalStateException("disk");

        assertThat(file().now("x", () -> true)).isFalse();
    }

    @Test
    void aNewerValueWhoseThreadCouldNotStartSurvivesTheWriteOfTheOlderOne() {
        List<LatestWrite<String>> self = new java.util.ArrayList<>();
        self.add(new LatestWrite<>(
                "x",
                value -> {
                    if (value.equals("old")) {
                        scheduler.apartThrows = new OutOfMemoryError("no thread");
                        assertThatThrownBy(() -> self.getFirst().later("new")).isInstanceOf(OutOfMemoryError.class);
                    }
                    return disk.add(value);
                },
                scheduler,
                clock,
                log));

        self.getFirst().later("old");
        anHourLater(self.getFirst());

        assertThat(disk).containsExactly("old", "new");
    }

    @Test
    void aStopDoesNotWaitForAWriteThatHangs() throws Exception {
        CountDownLatch disk = new CountDownLatch(1);
        scheduler.holdApart = true;
        LatestWrite<String> file = new LatestWrite<>(
                "The thing",
                value -> {
                    try {
                        return disk.await(5, TimeUnit.SECONDS) && false;
                    } catch (InterruptedException e) {
                        return false;
                    }
                },
                scheduler,
                clock,
                log);
        file.later("x");

        long before = System.nanoTime();
        file.stop(Duration.ofMillis(100));
        // A second stop finds the lock held by the first write.
        file.stop(Duration.ofMillis(100));

        assertThat(Duration.ofNanos(System.nanoTime() - before)).isLessThan(Duration.ofSeconds(4));
        assertThat(log.lines).anyMatch(line -> line.startsWith("WARN") && line.contains("The thing"));
        disk.countDown();
    }

    @Test
    void aClockSetBackDoesNotHoldUpTheRetry() {
        LatestWrite<String> file = file();
        broken = new IllegalStateException("disk");
        file.later("x");
        broken = null;

        clock.setBack(Duration.ofHours(2));
        clock.now = clock.now.plusSeconds(61);
        file.retry();

        assertThat(disk).containsExactly("x");
    }

    @Test
    void aFailedWriteIsNotTriedAgainWithinAMinute() {
        LatestWrite<String> file = file();
        broken = new IllegalStateException("disk");
        file.later("x");
        broken = null;

        clock.now = clock.now.plusSeconds(59);
        file.retry();
        assertThat(disk).isEmpty();

        clock.now = clock.now.plusSeconds(2);
        file.retry();
        assertThat(disk).containsExactly("x");
    }

    @Test
    void aRetryDoesNotWriteOnTheCallersThreadNorTwiceAtOnce() {
        LatestWrite<String> file = file();
        broken = new IllegalStateException("disk");
        file.later("x");
        broken = null;
        scheduler.holdApart = true;

        anHourLater(file);
        anHourLater(file);

        assertThat(disk).isEmpty();
        assertThat(scheduler.held).hasSize(1);
        scheduler.held.getFirst().run();
        assertThat(disk).containsExactly("x");
    }

    @Test
    void theOldInstancesHungWriteNeverLandsOnTheNewOne() throws Exception {
        aReload(true);
    }

    @Test
    void theOldInstancesHungWriteThatFailsIsNotTriedAgain() throws Exception {
        aReload(false);
    }

    private void aReload(boolean hungWriteSucceeds) throws Exception {
        CountDownLatch hung = new CountDownLatch(1);
        CountDownLatch writing = new CountDownLatch(1);
        scheduler.apartOnThreads = true;
        LatestWrite<String> old = new LatestWrite<>(
                "Shared",
                value -> {
                    if (value.equals("old")) {
                        writing.countDown();
                        try {
                            hung.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                        return hungWriteSucceeds && disk.add(value);
                    }
                    return disk.add(value);
                },
                scheduler,
                clock,
                log);
        old.later("old");
        assertThat(writing.await(5, TimeUnit.SECONDS)).isTrue();
        old.later("waiting at the stop");
        old.stop(Duration.ofMillis(100));

        LatestWrite<String> next = new LatestWrite<>("Shared", disk::add, scheduler, clock, log);
        next.later("new");
        scheduler.threads.getLast().join(Duration.ofMillis(200));
        assertThat(disk).isEmpty();

        hung.countDown();
        for (Thread thread : scheduler.threads) {
            thread.join(Duration.ofSeconds(10));
        }
        old.later("late");
        old.now("late", () -> true);
        anHourLater(old);
        old.flush();
        for (Thread thread : scheduler.threads) {
            thread.join(Duration.ofSeconds(10));
        }

        List<String> expected = hungWriteSucceeds ? List.of("old", "new") : List.of("new");
        assertThat(disk).containsExactlyElementsOf(expected);
    }

    @Test
    void aWriteThatOutlivesTheStopDoesNotRunWhatComesAfterIt() throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch writing = new CountDownLatch(1);
        List<String> after = new CopyOnWriteArrayList<>();
        scheduler.apartOnThreads = true;
        LatestWrite<String> file = new LatestWrite<>(
                "The thing",
                value -> {
                    writing.countDown();
                    try {
                        return held.await(5, TimeUnit.SECONDS) && disk.add(value);
                    } catch (InterruptedException e) {
                        return false;
                    }
                },
                scheduler,
                clock,
                log);
        file.later("x", () -> after.add("ran"));
        assertThat(writing.await(5, TimeUnit.SECONDS)).isTrue();

        file.stop(Duration.ofMillis(100));
        held.countDown();
        for (Thread thread : scheduler.threads) {
            thread.join(Duration.ofSeconds(10));
        }

        assertThat(disk).containsExactly("x");
        assertThat(after).isEmpty();
    }

    @Test
    void theStopsOwnWriteStillRunsWhatComesAfterIt() {
        List<String> after = new CopyOnWriteArrayList<>();
        scheduler.holdApart = true;
        LatestWrite<String> file = file();
        file.later("x", () -> after.add("ran"));

        file.stop(Duration.ofSeconds(5));

        assertThat(after).containsExactly("ran");
    }

    @Test
    void aChangeMadeWhileNowAsksIsNotThrownAway() {
        scheduler.holdApart = true;
        LatestWrite<String> file = file();

        file.now("step", () -> {
            file.later("admin");
            return true;
        });
        file.flush();

        assertThat(disk).containsExactly("step", "admin");
    }
}
