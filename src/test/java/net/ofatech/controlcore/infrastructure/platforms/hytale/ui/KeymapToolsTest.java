package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.settings.SettingType;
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

    private static SettingSnapshot action(String key, String keys, boolean own) {
        return new SettingSnapshot(
                SettingDefinition.player("acme", key, SettingType.text(200), "none")
                        .named(key),
                keys,
                own);
    }

    private static void row(Map<PanelSection, SectionState> states, PanelSection key, SettingSnapshot snapshot) {
        SectionState state = states.computeIfAbsent(key, ignored -> new SectionState());
        state.index(snapshot.id(), state.indexes().size());
        state.remember(snapshot);
    }

    private static SettingsSection keysSection(PanelSection key) {
        return SettingsSection.keymaps(
                null,
                key == PanelSection.SERVER_KEYMAPS ? SettingScope.SERVER : SettingScope.PLAYER,
                Optional.empty(),
                "",
                TestTexts.english(),
                () -> false);
    }

    private static String note(Map<PanelSection, SectionState> states, PanelSection key, SettingSnapshot saved) {
        KeymapTools tools = new KeymapTools(
                Look.SLATE,
                states,
                null,
                Optional.empty(),
                Optional.empty(),
                null,
                null,
                () -> false,
                TestTexts.english(),
                null);
        return tools.conflictNote(key, keysSection(key), saved);
    }

    @Test
    void aServerKeyIsFlaggedAgainstAnActionTheViewerBoundToTheSameKeyHimself() {
        Map<PanelSection, SectionState> states = new EnumMap<>(PanelSection.class);
        SettingSnapshot dig = action("dig", "G", false);
        SettingSnapshot jump = action("jump", "F", false);
        row(states, PanelSection.SERVER_KEYMAPS, dig);
        row(states, PanelSection.SERVER_KEYMAPS, jump);
        row(states, PanelSection.KEYMAPS, action("dig", "G", false));
        row(states, PanelSection.KEYMAPS, action("jump", "R", true));
        SettingSnapshot saved = action("dig", "R", false);
        row(states, PanelSection.SERVER_KEYMAPS, saved);
        row(states, PanelSection.KEYMAPS, action("dig", "R", false));

        assertThat(note(states, PanelSection.SERVER_KEYMAPS, saved)).isEqualTo(" Also used by: jump.");
    }

    @Test
    void aServerKeyIsNotFlaggedWhenTheViewerHasHisOwnKeyForThatActionOrNoSuchBind() {
        Map<PanelSection, SectionState> states = new EnumMap<>(PanelSection.class);
        row(states, PanelSection.SERVER_KEYMAPS, action("jump", "F", false));
        SettingSnapshot saved = action("dig", "R", false);
        row(states, PanelSection.SERVER_KEYMAPS, saved);
        row(states, PanelSection.KEYMAPS, action("jump", "R", true));
        row(states, PanelSection.KEYMAPS, action("dig", "G", true));

        assertThat(note(states, PanelSection.SERVER_KEYMAPS, saved)).isEmpty();
    }

    @Test
    void aServerKeyIsNotFlaggedAgainstAViewerRowThatOnlyFollowsAnOlderServerKey() {
        Map<PanelSection, SectionState> states = new EnumMap<>(PanelSection.class);
        row(states, PanelSection.SERVER_KEYMAPS, action("jump", "T", false));
        SettingSnapshot saved = action("dig", "R", false);
        row(states, PanelSection.SERVER_KEYMAPS, saved);
        row(states, PanelSection.KEYMAPS, action("jump", "R", false));

        assertThat(note(states, PanelSection.SERVER_KEYMAPS, saved)).isEmpty();
    }

    @Test
    void anActionBoundTwiceIsListedOnce() {
        Map<PanelSection, SectionState> states = new EnumMap<>(PanelSection.class);
        row(states, PanelSection.SERVER_KEYMAPS, action("jump", "R", false));
        SettingSnapshot saved = action("dig", "R", false);
        row(states, PanelSection.SERVER_KEYMAPS, saved);
        row(states, PanelSection.KEYMAPS, action("jump", "R", true));
        row(states, PanelSection.KEYMAPS, action("dig", "R", false));

        assertThat(note(states, PanelSection.SERVER_KEYMAPS, saved)).isEqualTo(" Also used by: jump.");
    }

    @Test
    void aPlayersOwnKeyIsOnlyComparedWithWhatThatPlayerCanPressNow() {
        Map<PanelSection, SectionState> states = new EnumMap<>(PanelSection.class);
        row(states, PanelSection.SERVER_KEYMAPS, action("jump", "R", false));
        row(states, PanelSection.SERVER_KEYMAPS, action("fly", "R", false));
        row(states, PanelSection.SERVER_KEYMAPS, action("dig", "G", false));
        row(states, PanelSection.KEYMAPS, action("jump", "T", true));
        SettingSnapshot saved = action("dig", "R", true);
        row(states, PanelSection.KEYMAPS, saved);
        row(states, PanelSection.KEYMAPS, action("sit", "R", false));

        assertThat(note(states, PanelSection.KEYMAPS, saved)).isEqualTo(" Also used by: sit.");
    }

    @Test
    void settingsThatAreNotKeysAreNeverComparedWithKeys() {
        Map<PanelSection, SectionState> states = new EnumMap<>(PanelSection.class);
        row(states, PanelSection.SETTINGS, action("motd", "R", true));
        row(states, PanelSection.PREFS, action("nick", "R", true));
        row(states, PanelSection.HUB_PLAYER, action("title", "R", true));
        SettingSnapshot saved = action("dig", "R", true);
        row(states, PanelSection.KEYMAPS, saved);

        assertThat(note(states, PanelSection.KEYMAPS, saved)).isEmpty();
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
