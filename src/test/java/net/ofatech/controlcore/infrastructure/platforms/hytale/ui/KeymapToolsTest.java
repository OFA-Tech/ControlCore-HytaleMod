package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.ports.game.InputProbe;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.Test;

class KeymapToolsTest {

    private static PanelAction typed(String hold, String key, String typed) {
        PanelAction action = new PanelAction();
        action.edit = hold;
        action.bindKeys = key;
        action.typedKeys = typed;
        return action;
    }

    @Test
    void typedKeysWinOnlyOnceTheyDifferFromWhatTheFormShowed() {
        assertThat(KeyBindForm.keysOf(typed("CTRL", "F", ""), "none")).isEqualTo("CTRL+F");
        assertThat(KeyBindForm.keysOf(typed("CTRL", "F", "  "), "none")).isEqualTo("CTRL+F");
        assertThat(KeyBindForm.keysOf(typed("CTRL", "F", "CTRL + R | G"), "CTRL + R | G"))
                .isEqualTo("CTRL+F | G");
        assertThat(KeyBindForm.keysOf(typed("NONE", "R", "ctrl+shift+f | g"), "none"))
                .isEqualTo("ctrl+shift+f | g");
    }

    @Test
    void theKeyFieldShowsTheWholeValueAndNothingForNone() {
        UICommandBuilder commands = new UICommandBuilder();
        SettingRows.showKeys(TestTexts.english(), "#H", "#K", "#E", "CTRL + F | G", false, commands);
        SettingRows.showKeys(TestTexts.english(), "#H", "#K", "#E", "none", false, commands);

        assertThat(Arrays.stream(commands.getCommands())
                        .filter(command -> "#E.Value".equals(command.selector))
                        .map(command -> command.data))
                .satisfiesExactly(
                        first -> assertThat(first).contains("CTRL + F | G"),
                        second -> assertThat(second).contains("\"\""));
    }

    private static final class Probe implements InputProbe {
        int toggled;
        int tested;

        @Override
        public boolean toggle(PlayerId player) {
            toggled++;
            return true;
        }

        @Override
        public boolean isOn(PlayerId player) {
            return false;
        }

        @Override
        public Result<Void> openKeyTest(PlayerId player, String target) {
            tested++;
            return Result.success(null);
        }
    }

    private static KeymapTools debugTools(Probe probe, boolean allowed) {
        return new KeymapTools(
                Look.SLATE,
                Map.of(),
                null,
                Optional.empty(),
                Optional.of(probe),
                null,
                PlayerId.of(UUID.randomUUID()),
                () -> allowed,
                TestTexts.english(),
                new KeymapTools.Host() {
                    @Override
                    public void send(UICommandBuilder update) {}

                    @Override
                    public void showLegend(UICommandBuilder update) {}

                    @Override
                    public SettingSnapshot latestOf(PanelSection key, String idText) {
                        return null;
                    }

                    @Override
                    public Integer indexOf(PanelSection key, String idText) {
                        return null;
                    }

                    @Override
                    public Result<SettingSnapshot> saveValue(
                            PanelSection key,
                            SettingsSection section,
                            String id,
                            Supplier<Result<SettingSnapshot>> change,
                            boolean controlAlreadyShowsValue,
                            UICommandBuilder update) {
                        return null;
                    }
                });
    }

    @Test
    void aPlayerWithTheDebugNodeButNoBindFormSeesTheDebugTools() {
        KeymapTools tools = debugTools(new Probe(), true);
        UICommandBuilder commands = new UICommandBuilder();

        tools.buildDebugTools(commands, new UIEventBuilder());

        assertThat(Arrays.stream(commands.getCommands())
                        .filter(command -> "#DebugTools.Visible".equals(command.selector))
                        .map(command -> command.data))
                .singleElement()
                .asString()
                .contains("true");
    }

    @Test
    void theDebugButtonsRunOnlyWhileTheRightIsStillThere() {
        Probe allowed = new Probe();
        Probe refused = new Probe();
        PanelAction toggle = new PanelAction();
        toggle.name = "ProbeToggle";
        PanelAction test = new PanelAction();
        test.name = "KeyTest";

        debugTools(allowed, true).handle(toggle);
        debugTools(allowed, true).handle(test);
        debugTools(refused, false).handle(toggle);
        debugTools(refused, false).handle(test);

        assertThat(allowed.toggled).isEqualTo(1);
        assertThat(allowed.tested).isEqualTo(1);
        assertThat(refused.toggled).isZero();
        assertThat(refused.tested).isZero();
    }

    @Test
    void theDebugToolsSitOutsideTheAdminOnlyKeymapGroup() throws IOException {
        List<String> lines = Files.readAllLines(Path.of("src/main/resources/looks/layouts/ControlPanel.ui"));
        String tools = lines.stream()
                .filter(line -> line.contains("Group #DebugTools"))
                .findFirst()
                .orElseThrow();
        String mine = lines.stream()
                .filter(line -> line.contains("Group #MyKeymaps"))
                .findFirst()
                .orElseThrow();

        assertThat(tools.indexOf('G')).isEqualTo(mine.indexOf('G'));
    }

    @Test
    void thePageHandsOverTheDebugToolsWithoutAskingForAdmin() throws IOException {
        String page = Files.readString(Path.of(
                "src/main/java/net/ofatech/controlcore/infrastructure/platforms/hytale/ui/ControlPanelPage.java"));

        assertThat(page).contains("includeRegisteredActions() ? content.debug()");
        assertThat(page).doesNotContain("manageKeys ? content.debug()");
    }

    @Test
    void playersWhoCannotAddBindsAreToldWhy() {
        KeymapTools tools = new KeymapTools(
                Look.SLATE, Map.of(), null, Optional.empty(), Optional.empty(), null, null, () -> false, null, null);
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
