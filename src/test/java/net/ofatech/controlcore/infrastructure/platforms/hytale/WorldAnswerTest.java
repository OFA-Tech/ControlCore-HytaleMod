package net.ofatech.controlcore.infrastructure.platforms.hytale;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * A change handed to a world must be told as it happened: one that never started does not run after the answer
 * "failed", and one that started is waited for, so it is recorded and the admin is told it worked.
 */
class WorldAnswerTest {

    private static final Duration SHORT = Duration.ofMillis(60);

    private static <T> void waitFor(CompletableFuture<T> future) throws Exception {
        future.get(5, TimeUnit.SECONDS);
    }

    @Test
    void aTaskThatDoesNotStartInTimeIsAnsweredFailedAndDoesNotRunWhenTheWorldGetsToIt() throws Exception {
        WorldAnswer<String> answer = WorldAnswer.giveUpAfter(SHORT, "failed");
        AtomicInteger ran = new AtomicInteger();
        Runnable task = () -> {
            if (!answer.start()) {
                return;
            }
            ran.incrementAndGet();
            answer.finish("done");
        };

        assertThat(answer.future().get(5, TimeUnit.SECONDS)).isEqualTo("failed");
        task.run();

        assertThat(ran).hasValue(0);
        assertThat(answer.future().get()).isEqualTo("failed");
    }

    @Test
    void aTaskThatStartedIsWaitedForEvenIfItTakesLongerThanTheLastMoment() throws Exception {
        WorldAnswer<String> answer = WorldAnswer.giveUpAfter(SHORT, "failed");
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        Thread world = new Thread(() -> {
            if (!answer.start()) {
                return;
            }
            started.countDown();
            try {
                go.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            answer.finish("done");
        });
        world.start();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        Thread.sleep(SHORT.toMillis() * 4);
        assertThat(answer.future()).isNotDone();
        go.countDown();
        waitFor(answer.future());

        assertThat(answer.future().get()).isEqualTo("done");
    }

    @Test
    void aTaskThatStartedBeforeTheLastMomentKeepsItsAnswerWhenTheTimerFiresAtOnce() throws Exception {
        WorldAnswer<String> answer = WorldAnswer.giveUpAfter(Duration.ZERO, "failed");
        boolean started = answer.start();
        if (started) {
            answer.finish("done");
        }

        // whichever won, the answer is the one of the side that won, and never both
        assertThat(answer.future().get(5, TimeUnit.SECONDS)).isEqualTo(started ? "done" : "failed");
    }

    @Test
    void aTaskHandedToAClosingWorldThatDroppedItIsAnsweredFailedAndDoesNotRunLater() throws Exception {
        WorldAnswer<String> answer = WorldAnswer.giveUpAfter(Duration.ofSeconds(30), "late");
        AtomicInteger ran = new AtomicInteger();
        Runnable task = () -> {
            if (answer.start()) {
                ran.incrementAndGet();
                answer.finish("done");
            }
        };

        answer.dropped("dropped");
        task.run();

        assertThat(answer.future().get(5, TimeUnit.SECONDS)).isEqualTo("dropped");
        assertThat(ran).hasValue(0);
    }

    @Test
    void whatWaitsForADroppedTaskDoesNotRunOnTheThreadOfTheClosingWorld() throws Exception {
        WorldAnswer<String> answer = WorldAnswer.giveUpAfter(Duration.ofSeconds(30), "late");
        Thread[] ranOn = new Thread[1];
        CompletableFuture<Void> waiter = answer.future().thenRun(() -> ranOn[0] = Thread.currentThread());

        answer.dropped("dropped");
        waitFor(waiter);

        assertThat(ranOn[0]).isNotNull().isNotSameAs(Thread.currentThread());
    }

    @Test
    void aTaskThatCouldNotBeHandedOverIsAnsweredFailedAndDoesNotRunLater() throws Exception {
        WorldAnswer<String> answer = WorldAnswer.giveUpAfter(Duration.ofSeconds(30), "late");
        AtomicInteger ran = new AtomicInteger();
        Runnable task = () -> {
            if (answer.start()) {
                ran.incrementAndGet();
                answer.finish("done");
            }
        };

        answer.giveUp("refused");
        task.run();

        assertThat(answer.future().get(5, TimeUnit.SECONDS)).isEqualTo("refused");
        assertThat(ran).hasValue(0);
    }

    @Test
    void aGiveUpAfterTheTaskStartedChangesNothing() throws Exception {
        WorldAnswer<String> answer = WorldAnswer.giveUpAfter(Duration.ofSeconds(30), "late");
        assertThat(answer.start()).isTrue();

        answer.giveUp("refused");
        answer.dropped("dropped");
        assertThat(answer.future()).isNotDone();
        answer.finish("done");

        assertThat(answer.future().get()).isEqualTo("done");
    }

    @Test
    void aTaskThatStartedAndAnswersThroughSomethingThatNeverAnswersIsAnsweredFailedAfterTheBound() throws Exception {
        CompletableFuture<String> theirs = new CompletableFuture<>();
        WorldAnswer<String> answer = WorldAnswer.over(theirs, Duration.ofSeconds(30), "late");
        assertThat(answer.start()).isTrue();

        answer.answerWithin(SHORT, "never answered");

        assertThat(theirs.get(5, TimeUnit.SECONDS)).isEqualTo("never answered");
    }

    @Test
    void theBoundDoesNotReplaceAnAnswerThatCameInTime() throws Exception {
        CompletableFuture<String> theirs = new CompletableFuture<>();
        WorldAnswer<String> answer = WorldAnswer.over(theirs, Duration.ofSeconds(30), "late");
        assertThat(answer.start()).isTrue();

        answer.answerWithin(SHORT, "never answered");
        answer.finish("done");
        Thread.sleep(SHORT.toMillis() * 4);

        assertThat(theirs.get()).isEqualTo("done");
    }

    @Test
    void theTaskStartsOnlyOnce() {
        WorldAnswer<String> answer = WorldAnswer.giveUpAfter(Duration.ofSeconds(30), "late");

        assertThat(answer.start()).isTrue();
        assertThat(answer.start()).isFalse();
    }
}
