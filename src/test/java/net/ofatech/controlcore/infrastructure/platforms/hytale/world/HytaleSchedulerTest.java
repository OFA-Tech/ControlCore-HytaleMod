package net.ofatech.controlcore.infrastructure.platforms.hytale.world;

import static org.assertj.core.api.Assertions.assertThat;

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
    private HytaleScheduler scheduler;
    private SchedulerService forMods;

    @BeforeEach
    void start() {
        TaskRegistry tasks =
                new TaskRegistry(new ArrayList<>(), () -> true, "off", HytaleLogger.get("test"), () -> pool);
        tasks.enable();
        Log log = new RecordingLog();
        scheduler = new HytaleScheduler(tasks, log);
        forMods = new SchedulerService(scheduler, Instant::now);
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
}
