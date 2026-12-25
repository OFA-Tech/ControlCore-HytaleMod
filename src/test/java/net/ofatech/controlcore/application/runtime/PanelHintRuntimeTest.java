package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PanelHintRuntimeTest extends RuntimeTestBase {

    private PlayerInfo ana;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
    }

    private void join() {
        platform.connectedPublisher.publish(new PlayerJoined(ana));
    }

    private long hints() {
        return platform.messenger.textsTo(ana.id()).stream()
                .filter(text -> text.contains("/prefs"))
                .count();
    }

    @Test
    void aNewPlayerIsToldTheirRealKeyOnceAndNeverAgain() {
        platform.commands.run("cc-bind", ana, Map.of("id", "controlcore:open-preferences", "keys", "alt+g"));

        join();
        join();

        assertThat(hints()).isEqualTo(1);
        assertThat(platform.messenger.textsTo(ana.id()))
                .anyMatch(text -> text.contains("ALT + G") && text.contains("/prefs"));
    }

    @Test
    void theDefaultKeyIsNamedWhenTheyChangedNothing() {
        join();

        assertThat(platform.messenger.textsTo(ana.id())).anyMatch(text -> text.contains("CTRL + F"));
    }

    @Test
    void whoOpenedThePanelBeforeIsNotToldAtAll() {
        platform.commands.run("prefs", ana, Map.of());

        join();

        assertThat(hints()).isZero();
    }

    @Test
    void whoHasNoKeyIsToldTheCommandAndWhereToSetOne() {
        platform.commands.run("cc-bind", ana, Map.of("id", "controlcore:open-preferences", "keys", "none"));

        join();

        assertThat(platform.messenger.textsTo(ana.id()))
                .anyMatch(text -> text.contains("/prefs") && !text.contains("Press"));
    }

    @Test
    void nothingIsShownWhileThePanelIsSwitchedOff() {
        platform.commands.run(
                "cc-set",
                platform.players.join("Admin"),
                Map.of("id", "controlcore:control-panel-enabled", "value", "off"));

        join();

        assertThat(hints()).isZero();
    }
}
