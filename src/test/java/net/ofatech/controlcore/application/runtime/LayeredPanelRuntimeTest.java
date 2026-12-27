package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.settings.LayeredEditor;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import org.junit.jupiter.api.Test;

class LayeredPanelRuntimeTest extends RuntimeTestBase {

    @Test
    void theRealPanelPassesTheLayersToAnAdminAndNotToAPlayer() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");
        PlayerInfo player = platform.players.join("Player");
        platform.deniedNodesFor.put(player.id(), List.of("settings", "admin"));
        ControlCoreApi.get()
                .settings()
                .register(SettingDefinition.player("homes", "show-hints", SettingType.bool(), true)
                        .layered());

        assertThat(layers(admin, COMMAND)).isTrue();
        assertThat(layers(player, "prefs")).isFalse();
    }

    private boolean layers(PlayerInfo who, String command) {
        assertThat(platform.commands.run(command, who, Map.of()).isSuccess()).isTrue();
        SettingsEditor settings = platform.controlPanel.lastContent.settings();
        return settings instanceof LayeredEditor layered && layered.layers().isPresent();
    }
}
