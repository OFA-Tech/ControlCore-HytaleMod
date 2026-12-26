package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.players.PlayerAction;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.TestTexts;
import org.junit.jupiter.api.Test;

/** A ban or mute takes any length the command takes: the dropdown, or what is typed beside it. */
class PlayerActionLengthTest {

    private final List<PlayerAction.Input> applied = new ArrayList<>();

    private PlayersView view() {
        return (PlayersView) Proxy.newProxyInstance(
                PlayersView.class.getClassLoader(), new Class<?>[] {PlayersView.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == PlayersView.Rights.class) {
                        return new PlayersView.Rights(
                                true, true, true, true, true, true, true, true, true, true, true, true, true, true);
                    }
                    if (method.getName().equals("apply")) {
                        applied.add((PlayerAction.Input) args[1]);
                        return CompletableFuture.completedFuture(Result.success("done"));
                    }
                    return method.getReturnType() == List.class ? List.of() : null;
                });
    }

    private PanelAction apply(String kind, String dropdown, String typed) {
        PanelAction apply = new PanelAction();
        apply.name = "PlayerActionApply";
        apply.form.put("Kind", kind);
        apply.form.put("Player", "Steve");
        apply.form.put("Length", dropdown);
        apply.form.put("LengthText", typed);
        return apply;
    }

    private String lengthSent(String kind, String dropdown, String typed) {
        applied.clear();
        PlayerActionForm form = new PlayerActionForm(view(), TestTexts.english());
        form.handle(apply(kind, dropdown, typed), update -> {}, pending -> {});
        assertThat(applied).hasSize(1);
        return applied.getFirst().length();
    }

    @Test
    void aTypedLengthIsUsedForBanAndMute() {
        assertThat(lengthSent("ban", "permanent", "12h")).isEqualTo("12h");
        assertThat(lengthSent("mute-add", "1d", " 2w ")).isEqualTo("2w");
        assertThat(lengthSent("ban", "7d", "30m")).isEqualTo("30m");
    }

    @Test
    void withNothingTypedTheDropdownIsUsed() {
        assertThat(lengthSent("ban", "7d", "")).isEqualTo("7d");
        assertThat(lengthSent("mute-add", "permanent", "  ")).isEqualTo("permanent");
    }

    @Test
    void aTypedLengthThatIsNotOneIsRefusedByTheSameCheckAsTheCommand() {
        assertThat(net.ofatech.controlcore.application.bans.BansService.duration(lengthSent("ban", "1h", "soon"))
                        .isFailure())
                .isTrue();
    }
}
