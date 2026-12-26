package net.ofatech.controlcore.application.players;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

public final class PlayerActSettings {

    private static final Text CATEGORY = Text.key("controlcore.settings.category.player_checks", "Player checks");

    private final Setting<List<String>> ignoredMods;
    private final Setting<List<String>> commands;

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
        this.commands = settings.register(SettingDefinition.server(
                                "controlcore",
                                "stopped-player-commands",
                                SettingType.textList(200, 128),
                                List.of("help"))
                        .named(Text.key(
                                "controlcore.settings.stopped_player_commands.name",
                                "Commands a stopped player may run"))
                        .describedAs(
                                Text.key(
                                        "controlcore.settings.stopped_player_commands.desc",
                                        "Command names, separated by commas, such as help. When a mod stops a player from running commands, only these commands and the ones that mod names as a way out still work. A name allows its subcommands too."))
                        .inCategory(CATEGORY))
                .value();
    }

    /** Normal form: lower case, no slash, one space between words. */
    Set<String> commands() {
        return commands.get().stream()
                .map(PlayerActService::normal)
                .filter(command -> !command.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    boolean ignored(String modId) {
        return ignoredMods.get().stream().anyMatch(id -> id.strip().equalsIgnoreCase(modId.strip()));
    }
}
