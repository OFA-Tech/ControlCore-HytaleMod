package net.ofatech.controlcore.application.controlpanel;

import java.util.stream.Stream;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.SettingsProvider;
import net.ofatech.controlcore.domain.ports.game.PlayerData;

public final class ControlPanelSettings {

    static final String ENABLED_ID = "controlcore:control-panel-enabled";
    static final String START_TAB_ID = "controlcore:panel-start-tab";
    static final String LAST_PAGE = "Last page used";
    static final String HINT_KEY = "panel-hint";

    private final Setting<Boolean> enabled;
    private final Setting<String> startTab;
    private final PlayerData playerData;

    public ControlPanelSettings(SettingsRegistry settings, SettingsProvider defaults, PlayerData playerData) {
        this.enabled = settings.register(SettingDefinition.server(
                                "controlcore",
                                "control-panel-enabled",
                                SettingType.bool(),
                                defaults.current().controlPanelEnabled())
                        .named(Text.key("controlcore.settings.control_panel_enabled.name", "Control panel enabled"))
                        .describedAs(Text.key(
                                "controlcore.settings.control_panel_enabled.desc",
                                "Whether admins can open the control panel with /open-admin-config. Players"
                                        + " can always open their preferences with /prefs.")))
                .value();
        this.startTab = settings.register(SettingDefinition.player(
                                "controlcore",
                                "panel-start-tab",
                                SettingType.choice(startPages()),
                                ControlPanelTab.HOME.label())
                        .named(Text.key("controlcore.settings.panel_start_tab.name", "Panel start tab"))
                        .describedAs(
                                Text.key("controlcore.settings.panel_start_tab.desc", "The page the panel opens on."))
                        .optionsKey("controlcore.tabs"))
                .value();
        this.playerData = playerData;
    }

    public boolean panelEnabled() {
        return enabled.get();
    }

    public boolean hintDone(PlayerId player) {
        return playerData.get(player, HINT_KEY).isPresent();
    }

    public void markHintDone(PlayerId player) {
        if (!hintDone(player)) {
            playerData.put(player, HINT_KEY, "done");
        }
    }

    public boolean startsOnLastPage(PlayerId player) {
        return LAST_PAGE.equalsIgnoreCase(startTab.get(player));
    }

    public ControlPanelTab startTab(PlayerId player) {
        return ControlPanelTab.fromLabel(startTab.get(player)).orElse(ControlPanelTab.HOME);
    }

    private static String[] startPages() {
        Stream<String> pages =
                ControlPanelTab.labels().stream().filter(label -> !label.equals(ControlPanelTab.HOME.label()));
        return Stream.concat(Stream.of(ControlPanelTab.HOME.label(), LAST_PAGE), pages)
                .toArray(String[]::new);
    }
}
