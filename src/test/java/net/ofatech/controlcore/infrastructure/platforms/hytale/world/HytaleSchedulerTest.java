package net.ofatech.controlcore.infrastructure.platforms.hytale.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.task.TaskRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.ofatech.controlcore.application.automation.SchedulerService;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HytaleSchedulerTest {

    private final ScheduledExecutorService pool = TaskRegistry.newScheduler(2);
    private final CountDownLatch stuck = new CountDownLatch(1);
    private final RecordingLog log = new RecordingLog();
    private HytaleScheduler scheduler;
    private TaskRegistry tasks;
    private SchedulerService forMods;

    @BeforeEach
    void start() {
        tasks = new TaskRegistry(new ArrayList<>(), () -> true, "off", HytaleLogger.get("test"), () -> pool);
        tasks.enable();
        scheduler = new HytaleScheduler(tasks, log);
        forMods = new SchedulerService(scheduler, Instant::now, log);
    }

    @AfterEach
    void stop() {
        stuck.countDown();
        pool.shutdownNow();
    }

    private void waitForever() {
        try {
            stuck.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void stuckModTasksHoldUpNeitherControlCoreNorOtherMods() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(5);
        for (int i = 0; i < 5; i++) {
            forMods.later(Duration.ZERO, () -> {
                started.countDown();
                waitForever();
            });
        }
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        CountDownLatch ran = new CountDownLatch(2);
        scheduler.runLater(Duration.ZERO, ran::countDown);
        forMods.later(Duration.ZERO, ran::countDown);

        assertThat(ran.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void aModTaskStillRunningIsNotStartedAgain() throws InterruptedException {
        AtomicInteger runs = new AtomicInteger();
        CountDownLatch dueTwiceMore = new CountDownLatch(3);
        forMods.every(Duration.ofSeconds(1), () -> {
            runs.incrementAndGet();
            waitForever();
        });
        scheduler.schedule(Duration.ofMillis(1100), Duration.ofSeconds(1), dueTwiceMore::countDown);

        assertThat(dueTwiceMore.await(10, TimeUnit.SECONDS)).isTrue();

        assertThat(runs).hasValue(1);
    }

    @Test
    void aFailingRunDoesNotStopLaterOnes() throws InterruptedException {
        CountDownLatch runs = new CountDownLatch(2);
        forMods.every(Duration.ofSeconds(1), () -> {
            runs.countDown();
            throw new NoClassDefFoundError("gone");
        });

        assertThat(runs.await(10, TimeUnit.SECONDS)).isTrue();
    }

    // Hytale never runs a repeating task again after one run threw.
    @Test
    void anErrorInOneRunDoesNotEndARepeatingTask() throws InterruptedException {
        for (Error thrown : new Error[] {new StackOverflowError("deep"), new NoSuchMethodError("old mod")}) {
            CountDownLatch runs = new CountDownLatch(3);
            var task = scheduler.schedule(Duration.ZERO, Duration.ofMillis(20), () -> {
                runs.countDown();
                throw thrown;
            });

            assertThat(runs.await(10, TimeUnit.SECONDS)).isTrue();
            task.cancel();
            assertThat(log.contains(thrown.getMessage())).isTrue();
        }
    }

    @Test
    void aFailureThatComesBackIsLoggedOnceAndThenCountedOnceAMinute() {
        var nanos = new java.util.concurrent.atomic.AtomicLong();
        var failure = new java.util.concurrent.atomic.AtomicReference<RuntimeException>(
                new IllegalStateException("first kind"));
        Runnable safe = new HytaleScheduler(tasks, log, nanos::get)
                .safe(
                        () -> {
                            if (failure.get() != null) {
                                throw failure.get();
                            }
                        },
                        true);

        for (int i = 0; i < 5; i++) {
            safe.run();
        }
        assertThat(log.lines).hasSize(1);

        nanos.addAndGet(TimeUnit.SECONDS.toNanos(61));
        safe.run();
        safe.run();
        assertThat(log.lines).hasSize(2);
        assertThat(log.lines.get(1)).startsWith("WARN").contains("IllegalStateException", "5 times");

        failure.set(new IllegalArgumentException("other kind"));
        safe.run();
        assertThat(log.lines).hasSize(3);
        assertThat(log.lines.get(2)).startsWith("ERROR").contains("other kind");

        failure.set(null);
        safe.run();
        failure.set(new IllegalArgumentException("after a good run"));
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(61));
        safe.run();
        assertThat(log.lines).hasSize(4);
        assertThat(log.lines.get(3)).startsWith("ERROR").contains("after a good run");
    }

    @Test
    void aLogThatThrowsEndsNoRepeatingTask() {
        Log broken = new Log() {
            @Override
            public void debug(String message) {}

            @Override
            public void info(String message) {}

            @Override
            public void warn(String message) {}

            @Override
            public void error(String message, Throwable cause) {
                throw new IllegalStateException("log is closed");
            }
        };
        Runnable safe = new HytaleScheduler(tasks, broken)
                .safe(
                        () -> {
                            throw new IllegalStateException("work");
                        },
                        true);

        assertThatCode(safe::run).doesNotThrowAnyException();
    }

    @Test
    void aModTaskThatRunsOutOfMemoryIsLoggedAndThrownOn() throws InterruptedException {
        var uncaught = new java.util.concurrent.LinkedBlockingQueue<Throwable>();
        var before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> uncaught.add(failure));
        try {
            scheduler.runApart(() -> {
                throw new OutOfMemoryError("full");
            });

            assertThat(uncaught.poll(5, java.util.concurrent.TimeUnit.SECONDS)).isInstanceOf(OutOfMemoryError.class);
            assertThat(log.contains("full")).isTrue();
            assertThat(log.contains("A mod's")).isFalse();
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
        }
    }

    @Test
    void aRepeatingTaskThatRunsOutOfMemoryIsLoggedAndRunsAgain() throws InterruptedException {
        CountDownLatch runs = new CountDownLatch(2);
        scheduler.schedule(Duration.ZERO, Duration.ofMillis(20), () -> {
            runs.countDown();
            throw new OutOfMemoryError("deliberate");
        });

        assertThat(runs.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(log.contains("deliberate")).isTrue();
    }

    @Test
    void outOfMemoryInAOneTimeTaskIsNotSwallowed() {
        Runnable safe = scheduler.safe(
                () -> {
                    throw new OutOfMemoryError("full");
                },
                false);

        assertThatThrownBy(safe::run).isInstanceOf(OutOfMemoryError.class);
    }

    @Test
    void aRepeatingTaskThatThrewRunsAgain() throws InterruptedException {
        CountDownLatch runs = new CountDownLatch(2);
        scheduler.schedule(Duration.ZERO, Duration.ofMillis(20), () -> {
            runs.countDown();
            throw new AssertionError("deliberate");
        });

        assertThat(runs.await(10, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void workInTurnWaitsForARunningTimer() throws InterruptedException {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread timer = Thread.ofVirtual()
                .start(scheduler.safe(
                        () -> {
                            inside.countDown();
                            try {
                                release.await(5, TimeUnit.SECONDS);
                            } catch (InterruptedException e) {
                                throw new IllegalStateException(e);
                            }
                        },
                        false));
        assertThat(inside.await(5, TimeUnit.SECONDS)).isTrue();
        Thread apart = Thread.ofVirtual().start(() -> scheduler.inTurn(() -> null));

        assertThat(apart.join(Duration.ofMillis(200))).isFalse();
        release.countDown();
        assertThat(apart.join(Duration.ofSeconds(5))).isTrue();
        timer.join();
    }

    @Test
    void aTimerBesideTheOthersRunsWhileOneHoldsTheTurn() throws InterruptedException {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch ran = new CountDownLatch(1);
        scheduler.runLater(Duration.ZERO, () -> {
            inside.countDown();
            waitForever();
        });
        assertThat(inside.await(5, TimeUnit.SECONDS)).isTrue();

        scheduler.scheduleBeside(Duration.ZERO, Duration.ofMillis(20), ran::countDown);

        assertThat(ran.await(5, TimeUnit.SECONDS)).isTrue();
    }
}
