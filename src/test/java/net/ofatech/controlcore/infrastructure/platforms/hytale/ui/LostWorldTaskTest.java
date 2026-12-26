package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.fakes.TestTexts;
import org.junit.jupiter.api.Test;

/** A closing world refuses or drops the task a page hands it; the page must not wait for it for ever. */
class LostWorldTaskTest {

    private final CompletableFuture<Result<String>> answer = new CompletableFuture<>();
    private final AtomicInteger toggles = new AtomicInteger();

    private PlayersView view() {
        return (PlayersView) Proxy.newProxyInstance(
                PlayersView.class.getClassLoader(), new Class<?>[] {PlayersView.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == PlayersView.Rights.class) {
                        return new PlayersView.Rights(
                                true, true, true, true, true, true, true, true, true, true, true, true, true, true);
                    }
                    if (method.getName().equals("toggleGameMode")) {
                        toggles.incrementAndGet();
                        return answer;
                    }
                    if (method.getName().equals("apply")) {
                        return answer;
                    }
                    return method.getReturnType() == List.class ? List.of() : null;
                });
    }

    @Test
    void theActionFormIsFreeAsSoonAsTheAnswerIsThere() {
        PlayerActionForm form = new PlayerActionForm(view(), TestTexts.english());
        PanelAction apply = new PanelAction();
        apply.name = "PlayerActionApply";

        // The world drops the task that would have shown the answer.
        form.handle(apply, update -> {}, pending -> {});
        assertThat(form.busy()).isTrue();
        CompletableFuture.runAsync(() -> answer.complete(Result.success("done")))
                .join();

        assertThat(form.busy()).isFalse();
    }

    @Test
    void aLostQuietRetryIsPlannedAgain() throws InterruptedException {
        Semaphore asked = new Semaphore(0);
        PlayersTab tab = new PlayersTab(
                null, view(), null, Optional.empty(), TestTexts.english(), host(asked::release), new RecordingLog());
        PanelAction typed = new PanelAction();
        typed.name = "PlayerSearch";

        for (int attempt = 1; attempt <= 2; attempt++) {
            tab.handle(typed);
            assertThat(tab.refreshNow()).isFalse();
            assertThat(asked.tryAcquire(10, TimeUnit.SECONDS))
                    .as("retry " + attempt)
                    .isTrue();
        }
    }

    @Test
    void aRowIsFreeAsSoonAsTheAnswerIsThereWhenTheWorldDropsTheTask() {
        PlayersTab tab = new PlayersTab(
                null, view(), null, Optional.empty(), TestTexts.english(), host(() -> {}), new RecordingLog());
        PanelAction toggle = new PanelAction();
        toggle.name = "PlayerGameMode";
        toggle.id = "someone";

        tab.handle(toggle);
        CompletableFuture.runAsync(() -> answer.complete(Result.success("done")))
                .join();
        tab.handle(toggle);

        assertThat(toggles).hasValue(2);
    }

    private PlayersTab.Host host(Runnable onLater) {
        return new PlayersTab.Host() {
            @Override
            public void rebuild() {}

            @Override
            public void send(UICommandBuilder update) {}

            @Override
            public void later(Runnable work) {
                onLater.run();
            }

            @Override
            public PlayerRef viewer() {
                return null;
            }

            @Override
            public void resize(String element, int pixels, UICommandBuilder update) {}
        };
    }

    @Test
    void workForAClosedPageDrawsNothing() {
        PlayerActionForm form = new PlayerActionForm(view(), TestTexts.english());
        PanelAction apply = new PanelAction();
        apply.name = "PlayerActionApply";
        boolean[] open = {true};
        List<String> drawn = new ArrayList<>();
        form.handle(
                apply,
                update -> {},
                pending -> pending.thenAccept(
                        result -> ControlPanelPage.onlyWhileOpen(() -> open[0], () -> drawn.add("drawn"))
                                .run()));

        open[0] = false;
        answer.complete(Result.success("done"));

        assertThat(drawn).isEmpty();
    }
}
