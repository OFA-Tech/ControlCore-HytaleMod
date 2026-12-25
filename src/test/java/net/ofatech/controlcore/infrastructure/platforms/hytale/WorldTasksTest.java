package net.ofatech.controlcore.infrastructure.platforms.hytale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class WorldTasksTest {

    private final Queue<Runnable> queue = new ArrayDeque<>();
    private final Executor world = queue::add;
    private final List<String> heard = new ArrayList<>();
    private final RecordingLog log = new RecordingLog();

    @Test
    void aTaskTheWorldDropsIsReported() {
        assertThat(WorldTasks.run(world, () -> heard.add("ran"), () -> heard.add("dropped"), log))
                .isTrue();

        // What World.cancelQueuedTasks does to a queued task.
        if (queue.poll() instanceof Future<?> queued) {
            queued.cancel(false);
        }

        assertThat(heard).containsExactly("dropped");
    }

    @Test
    void aTaskThatRunsIsNotAlsoReportedDroppedAndStillThrows() {
        WorldTasks.run(world, () -> heard.add("ran"), () -> heard.add("dropped"), log);
        Runnable first = queue.poll();
        first.run();
        if (first instanceof Future<?> queued) {
            queued.cancel(false);
        }
        WorldTasks.run(
                world,
                () -> {
                    throw new IllegalStateException("broken task");
                },
                () -> heard.add("dropped"),
                log);

        assertThatThrownBy(() -> queue.poll().run()).hasMessageContaining("broken task");
        assertThat(heard).containsExactly("ran");
    }

    @Test
    void aWorldThatRefusesReportsOnlyThroughTheAnswer() {
        Executor closed = task -> {
            throw new IllegalStateException("closed");
        };

        assertThat(WorldTasks.run(closed, () -> heard.add("ran"), () -> heard.add("dropped"), log))
                .isFalse();
        assertThat(heard).isEmpty();
    }

    @Test
    void aDroppedReportThatThrowsDoesNotStopTheOthersBeingTold() {
        WorldTasks.run(
                world,
                () -> {},
                () -> {
                    throw new StackOverflowError("first waiter");
                },
                log);
        WorldTasks.run(world, () -> {}, () -> heard.add("second dropped"), log);

        // World.cancelQueuedTasks, one loop over everything queued.
        while (queue.poll() instanceof Future<?> queued) {
            queued.cancel(false);
        }

        assertThat(heard).containsExactly("second dropped");
        assertThat(log.contains("first waiter")).isTrue();
    }

    @Test
    void aWorldThatClosesWhileTheTaskRunsReportsOnlyThatItRan() {
        WorldTasks.run(
                world,
                () -> {
                    ((Future<?>) running).cancel(false);
                    heard.add("ran");
                },
                () -> heard.add("dropped"),
                log);
        running = queue.peek();

        queue.poll().run();

        assertThat(heard).containsExactly("ran");
    }

    private Runnable running;
}
