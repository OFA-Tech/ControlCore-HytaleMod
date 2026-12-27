package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.ControlPanelContent;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.text.Translator;

/** Which settings sections the control panel of one player holds. */
final class PanelSections {

    private PanelSections() {}

    static void fill(
            Map<PanelSection, SettingsSection> sections,
            ControlPanelContent content,
            ControlPanelRequest shown,
            boolean manageKeys,
            Optional<PlayerId> viewer,
            Translator tr) {
        if (shown.includeServerSettings()) {
            sections.put(
                    PanelSection.SERVER_CONFIG,
                    new SettingsSection(
                            content.serverConfig(),
                            SettingScope.SERVER,
                            viewer,
                            tr.t("controlcore.panel.empty.server_config"),
                            tr));
            sections.put(
                    PanelSection.SETTINGS,
                    new SettingsSection(
                                    content.settings(),
                                    SettingScope.SERVER,
                                    viewer,
                                    tr.t("controlcore.panel.empty.settings"),
                                    tr)
                            .worlds(content.worlds()));
        }
        if (shown.includePlayerPreferences()) {
            sections.put(
                    PanelSection.PREFS,
                    new SettingsSection(
                            content.settings(),
                            SettingScope.PLAYER,
                            viewer,
                            tr.t("controlcore.panel.empty.prefs"),
                            tr));
        }
        if (shown.includeRegisteredActions()) {
            sections.put(
                    PanelSection.KEYMAPS,
                    SettingsSection.keymaps(
                            content.keymaps(),
                            SettingScope.PLAYER,
                            viewer,
                            tr.t("controlcore.panel.empty.keymaps"),
                            tr,
                            content.keyDetection()::allKeys));
        }
        if (manageKeys) {
            sections.put(
                    PanelSection.SERVER_KEYMAPS,
                    SettingsSection.keymaps(
                            content.keymaps(),
                            SettingScope.SERVER,
                            viewer,
                            tr.t("controlcore.panel.empty.server_keymaps"),
                            tr,
                            content.keyDetection()::allKeys));
        }
    }
}
