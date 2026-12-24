package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.Test;

class KeymapToolsTest {

    @Test
    void playersWhoCannotAddBindsAreToldWhy() {
        KeymapTools tools =
                new KeymapTools(Look.SLATE, Map.of(), null, Optional.empty(), Optional.empty(), null, null, null, null);
        UICommandBuilder commands = new UICommandBuilder();

        tools.showKeymapMode(commands);

        assertThat(Arrays.stream(commands.getCommands())
                        .filter(command -> "#BindsNeedAdmin.Visible".equals(command.selector))
                        .map(command -> command.data))
                .singleElement()
                .asString()
                .contains("true");
    }
}
