package net.ofatech.controlcore.application.players;

import java.util.List;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

public final class PlayerActSettings {

    private static final Text CATEGORY = Text.key("controlcore.settings.category.player_checks", "Player checks");

    private final Setting<List<String>> ignoredMods;

    public PlayerActSettings(SettingsRegistry settings) {
        this.ignoredMods = settings.register(SettingDefinition.server(
                                "controlcore",
                                "player-checks-ignored-mods",
                                SettingType.textList(200, 128),
                                List.<String>of())
                        .named(Text.key(
                                "controlcore.settings.player_checks_ignored_mods.name",
                                "Mods whose player checks are off"))
                        .describedAs(
                                Text.key(
                                        "controlcore.settings.player_checks_ignored_mods.desc",
                                        "Mod ids, separated by commas. A mod can stop a player from using land through trust, running commands, travelling and sending messages. ControlCore ignores the checks of the mods listed here."))
                        .inCategory(CATEGORY))
                .value();
    }

    boolean ignored(String modId) {
        return ignoredMods.get().stream().anyMatch(id -> id.strip().equalsIgnoreCase(modId.strip()));
    }
}
