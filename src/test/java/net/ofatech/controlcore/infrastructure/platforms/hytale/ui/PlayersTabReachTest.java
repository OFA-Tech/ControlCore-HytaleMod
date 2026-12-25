package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.Test;

/** Somebody who holds only players.kick, say, sees the list and that button, not the buttons that need more. */
class PlayersTabReachTest {

    private static PlayersView view(boolean inspect) {
        PlayersView.Entry other =
                new PlayersView.Entry("id-1", "Builder", true, false, false, false, false, false, "", "");
        return (PlayersView) Proxy.newProxyInstance(
                PlayersView.class.getClassLoader(), new Class<?>[] {PlayersView.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == PlayersView.Rights.class) {
                        return new PlayersView.Rights(
                                true, false, false, false, false, false, false, false, false, inspect);
                    }
                    if (method.getName().equals("list")) {
                        return List.of(other);
                    }
                    if (method.getName().equals("live") || method.getName().equals("resolve")) {
                        return CompletableFuture.completedFuture(Optional.empty());
                    }
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    if (method.getName().equals("viewer")) {
                        return "me";
                    }
                    return method.getReturnType() == List.class ? List.of() : null;
                });
    }

    private static List<String> shown(boolean inspect, String selector) {
        PlayersTab tab = new PlayersTab(
                Look.SLATE, view(inspect), null, Optional.empty(), TestTexts.english(), host(), new RecordingLog());
        UICommandBuilder commands = new UICommandBuilder();
        tab.build(commands, new UIEventBuilder());
        return Arrays.stream(commands.getCommands())
                .filter(command -> selector.equals(command.selector))
                .map(command -> String.valueOf(command.data))
                .toList();
    }

    @Test
    void theDetailsAndChatButtonsAreOnlyThereForWhoMayLookIntoPlayers() {
        assertThat(shown(false, "#PlayerChat.Visible"))
                .singleElement()
                .asString()
                .contains("false");
        assertThat(shown(false, "#PlayersRows[0] #Details.Visible"))
                .singleElement()
                .asString()
                .contains("false");
        assertThat(shown(true, "#PlayerChat.Visible"))
                .singleElement()
                .asString()
                .contains("true");
        assertThat(shown(true, "#PlayersRows[0] #Details.Visible"))
                .singleElement()
                .asString()
                .contains("true");
        assertThat(shown(false, "#PlayersRows[0] #Kick.Visible"))
                .singleElement()
                .asString()
                .contains("true");
    }

    private static PlayersTab.Host host() {
        return new PlayersTab.Host() {
            @Override
            public void rebuild() {}

            @Override
            public void send(UICommandBuilder update) {}

            @Override
            public void later(Runnable work) {}

            @Override
            public PlayerRef viewer() {
                return null;
            }

            @Override
            public void resize(String element, int pixels, UICommandBuilder update) {}
        };
    }
}
