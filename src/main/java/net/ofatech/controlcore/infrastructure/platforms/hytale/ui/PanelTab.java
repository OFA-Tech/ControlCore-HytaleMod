package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import net.ofatech.controlcore.domain.model.ControlPanelTab;

/** A tab of the control panel and the element group it shows (tabs that share a group share one element). */
enum PanelTab {
    HOME(ControlPanelTab.HOME, "#HubPage"),
    SERVER(ControlPanelTab.SERVER_CONFIGS, "#ServerTab"),
    PLAYERS(ControlPanelTab.PLAYERS, "#PlayersPanel"),
    SETTINGS(ControlPanelTab.MOD_SETTINGS, "#SettingsTab"),
    PLAYER(ControlPanelTab.PLAYER_PREFS, "#PlayerTab"),
    KEYMAP(ControlPanelTab.KEYMAPS, "#KeymapTab"),
    MODS(ControlPanelTab.MODS, "#ModsTab"),
    PERMISSIONS(ControlPanelTab.PERMISSIONS, "#PermissionsTab"),
    HISTORY(ControlPanelTab.HISTORY, "#HistoryTab"),
    HEALTH(ControlPanelTab.HEALTH, "#HealthTab"),
    AUTOMATION(ControlPanelTab.AUTOMATION, "#AutomationTab"),
    MOD_HUB(ControlPanelTab.MOD_HUB, "#HubPage"),
    LAND(ControlPanelTab.LAND, "#HubPage"),
    PEOPLE(ControlPanelTab.PEOPLE, "#HubPage"),
    WORLD(ControlPanelTab.WORLD, "#HubPage"),
    GUIDE(ControlPanelTab.GUIDE, "#HubPage");

    final ControlPanelTab tab;
    final String group;

    PanelTab(ControlPanelTab tab, String group) {
        this.tab = tab;
        this.group = group;
    }

    static PanelTab of(ControlPanelTab tab) {
        for (PanelTab candidate : values()) {
            if (candidate.tab == tab) {
                return candidate;
            }
        }
        return SERVER;
    }
}
