package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.players.PlayerAction;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.Test;

/** The first press of Forget player only asks; nothing is deleted before the second press for the same player. */
class ForgetConfirmTest {

    private final List<String> applied = new ArrayList<>();
    private final List<String> shown = new ArrayList<>();

    private PlayersView view() {
        PlayersView.Entry ana = new PlayersView.Entry("ana", "Ana", true, false, false, false, false, false, "", "");
        PlayersView.Entry mia = new PlayersView.Entry("mia", "Mia", true, false, false, false, false, false, "", "");
        return (PlayersView) Proxy.newProxyInstance(
                PlayersView.class.getClassLoader(), new Class<?>[] {PlayersView.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == PlayersView.Rights.class) {
                        return new PlayersView.Rights(
                                true, true, true, true, true, true, true, true, true, true, true, true);
                    }
                    if (method.getName().equals("list")) {
                        return List.of(ana, mia);
                    }
                    if (method.getName().equals("apply")) {
                        applied.add(((PlayerAction.Input) args[1]).player());
                        return CompletableFuture.completedFuture(Result.success("done"));
                    }
                    if (method.getName().equals("live") || method.getName().equals("resolve")) {
                        return CompletableFuture.completedFuture(Optional.empty());
                    }
                    if (method.getName().equals("viewer")) {
                        return "admin";
                    }
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    return method.getReturnType() == List.class ? List.of() : null;
                });
    }

    private PlayersTab tab() {
        PlayersTab tab = new PlayersTab(
                Look.SLATE,
                view(),
                null,
                Optional.empty(),
                TestTexts.english(),
                new PlayersTab.Host() {
                    @Override
                    public void rebuild() {
                        tab().build(new UICommandBuilder(), new UIEventBuilder());
                    }

                    @Override
                    public void send(UICommandBuilder update) {
                        for (var command : update.getCommands()) {
                            if ("#FooterStatus.Text".equals(command.selector)) {
                                shown.add(String.valueOf(command.data));
                            }
                        }
                    }

                    @Override
                    public void later(Runnable work) {
                        work.run();
                    }

                    @Override
                    public PlayerRef viewer() {
                        return null;
                    }

                    @Override
                    public void resize(String element, int pixels, UICommandBuilder update) {}
                },
                new RecordingLog());
        tab.build(new UICommandBuilder(), new UIEventBuilder());
        return tab;
    }

    private PanelAction forget(String player) {
        PanelAction apply = new PanelAction();
        apply.name = "PlayerActionApply";
        apply.form.put("Kind", PlayerAction.FORGET.id());
        apply.form.put("Player", player);
        return apply;
    }

    @Test
    void onePressAsksAndDeletesNothing() {
        PlayersTab tab = tab();
        tab.handle(forget("Ana"));

        assertThat(applied).isEmpty();
        assertThat(shown).singleElement().asString().contains("can't be undone", "may still hold");
    }

    @Test
    void pressesForDifferentPlayersDeleteNeither() {
        PlayersTab tab = tab();
        tab.handle(forget("Ana"));
        tab.handle(forget("Mia"));

        assertThat(applied).isEmpty();
    }

    @Test
    void twoPressesForTheSamePlayerDeleteThatPlayerOnly() {
        PlayersTab tab = tab();
        tab.handle(forget("Ana"));
        tab.handle(forget("Ana"));

        assertThat(applied).containsExactly("Ana");
    }
}
