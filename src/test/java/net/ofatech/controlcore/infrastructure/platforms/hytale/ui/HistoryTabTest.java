package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.history.HistoryView;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.Test;

class HistoryTabTest {

    private final List<Optional<Duration>> cleared = new ArrayList<>();
    private final List<Integer> asked = new ArrayList<>();
    private int rebuilds;
    private final net.ofatech.controlcore.fakes.RecordingLog log = new net.ofatech.controlcore.fakes.RecordingLog();

    private final HistoryTab tab = new HistoryTab(
            Look.SLATE,
            new HistoryView() {
                @Override
                public List<Entry> entries() {
                    return List.of();
                }

                @Override
                public List<Entry> entries(int newest) {
                    asked.add(newest);
                    return List.of();
                }

                @Override
                public int total() {
                    return 450;
                }

                @Override
                public long newest() {
                    return 0;
                }

                @Override
                public Set<String> targets() {
                    return Set.of();
                }

                @Override
                public boolean canRollback() {
                    return true;
                }

                @Override
                public Result<String> rollback(long id) {
                    throw new AssertionError("the page must not wait for a world: it runs on one");
                }

                @Override
                public java.util.concurrent.CompletableFuture<Result<String>> rollbackLater(long id) {
                    rolledBack.add(id);
                    if (viewThrows) {
                        throw new IllegalStateException("the editor failed");
                    }
                    return pendingUndo;
                }

                @Override
                public boolean canClear() {
                    return true;
                }

                @Override
                public Result<String> clear(Optional<Duration> olderThan) {
                    cleared.add(olderThan);
                    return Result.success("");
                }
            },
            TestTexts.english(),
            new HistoryTab.Host() {
                @Override
                public void rebuild() {
                    rebuilds++;
                }

                @Override
                public void send(UICommandBuilder update) {
                    footers.add(footerText(update));
                }

                @Override
                public void showRestartNotice(UICommandBuilder update) {}

                @Override
                public void whileOpenOrTell(Runnable work, String closedText) {
                    shownLater.add(closedText);
                    work.run();
                }
            },
            log);

    private final List<Long> rolledBack = new ArrayList<>();
    private final List<String> shownLater = new ArrayList<>();
    private final List<String> footers = new ArrayList<>();
    private java.util.concurrent.CompletableFuture<Result<String>> pendingUndo =
            new java.util.concurrent.CompletableFuture<>();
    private boolean viewThrows;

    private static String footerText(UICommandBuilder update) {
        return java.util.Arrays.stream(update.getCommands())
                .filter(command -> "#FooterStatus.Text".equals(command.selector))
                .map(command -> String.valueOf(command.data))
                .findFirst()
                .orElse("");
    }

    private void pressRollback() {
        PanelAction action = new PanelAction();
        action.name = "HistoryRollback";
        action.id = "7";
        assertThat(tab.handle(action)).isTrue();
    }

    @Test
    void anUndoThatEndsInAnExceptionShowsAnErrorAndIsLogged() {
        pressRollback();
        pendingUndo.completeExceptionally(new IllegalStateException("world gone wrong"));

        assertThat(shownLater).hasSize(1);
        assertThat(shownLater.getFirst()).isNotBlank().doesNotContain("world gone wrong");
        assertThat(footers).singleElement().asString().contains(shownLater.getFirst());
        assertThat(rebuilds).isZero();
        assertThat(log.lines).anyMatch(line -> line.contains("rolled back") || line.contains("undo"));
    }

    @Test
    void aViewThatThrowsWhenAskedShowsAnErrorAndIsLogged() {
        viewThrows = true;

        pressRollback();

        assertThat(shownLater).hasSize(1);
        assertThat(footers).singleElement().asString().contains(shownLater.getFirst());
        assertThat(log.lines).isNotEmpty();
    }

    @Test
    void aRollbackPressDoesNotWaitForTheAnswerAndShowsItWhenItComes() {
        PanelAction action = new PanelAction();
        action.name = "HistoryRollback";
        action.id = "7";
        assertThat(tab.handle(action)).isTrue();
        assertThat(rolledBack).containsExactly(7L);
        assertThat(rebuilds).isZero();
        assertThat(shownLater).isEmpty();
        pendingUndo.complete(Result.success("Change #7 rolled back"));
        assertThat(rebuilds).isEqualTo(1);
        assertThat(shownLater).hasSize(1);
    }

    @Test
    void anyNumberOfDaysUpTo3650IsClearedOnTheSecondPress() {
        press("HistoryClear", "45");
        assertThat(cleared).isEmpty();
        press("HistoryClear", "45");
        press("HistoryClear", "3650d");
        press("HistoryClear", "3650d");
        press("HistoryClear", "all");
        press("HistoryClear", "all");

        assertThat(cleared)
                .containsExactly(
                        Optional.of(Duration.ofDays(45)), Optional.of(Duration.ofDays(3650)), Optional.empty());
    }

    @Test
    void aBadNumberOfDaysClearsNothingEvenOnTheSecondPress() {
        for (String bad : List.of("0", "3651", "soon", "-5")) {
            press("HistoryClear", bad);
            press("HistoryClear", bad);
        }

        assertThat(cleared).isEmpty();
    }

    @Test
    void theOlderButtonAsksForTwoHundredMoreEachTime() {
        tab.build(new UICommandBuilder(), new com.hypixel.hytale.server.core.ui.builder.UIEventBuilder());
        press("HistoryOlder", "");
        press("HistoryOlder", "");

        assertThat(rebuilds).isEqualTo(2);
        tab.build(new UICommandBuilder(), new com.hypixel.hytale.server.core.ui.builder.UIEventBuilder());
        assertThat(asked).containsExactly(200, 600);
    }

    private void press(String name, String value) {
        PanelAction action = new PanelAction();
        action.name = name;
        action.value = value;
        assertThat(tab.handle(action)).isTrue();
    }
}
