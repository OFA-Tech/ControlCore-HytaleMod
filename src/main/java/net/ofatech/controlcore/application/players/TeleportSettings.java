package net.ofatech.controlcore.application.players;

import java.time.Duration;
import java.util.List;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

public final class TeleportSettings {

    private static final Text CATEGORY = Text.key("controlcore.settings.category.social", "Messages");

    private final Setting<Boolean> on;
    private final Setting<List<String>> closedWorlds;
    private final Setting<Integer> wait;

    public TeleportSettings(SettingsRegistry settings) {
        this.on = settings.register(
                        SettingDefinition.server("controlcore", "teleport-requests", SettingType.bool(), true)
                                .named(Text.key("controlcore.settings.teleport_requests.name", "Teleport requests"))
                                .describedAs(Text.key(
                                        "controlcore.settings.teleport_requests.desc",
                                        "Players can ask to go to each other, inside one world."))
                                .inCategory(CATEGORY))
                .value();
        this.closedWorlds = settings.register(SettingDefinition.server(
                                "controlcore",
                                "teleport-closed-worlds",
                                SettingType.textList(200, 128),
                                List.<String>of())
                        .named(Text.key(
                                "controlcore.settings.teleport_closed_worlds.name", "Worlds without teleport requests"))
                        .describedAs(Text.key(
                                "controlcore.settings.teleport_closed_worlds.desc",
                                "World names, separated by commas."))
                        .inCategory(CATEGORY))
                .value();
        this.wait = settings.register(SettingDefinition.server(
                                "controlcore", "teleport-wait", SettingType.integer(0, 30), 3)
                        .named(Text.key("controlcore.settings.teleport_wait.name", "Wait before teleporting"))
                        .describedAs(Text.key(
                                "controlcore.settings.teleport_wait.desc",
                                "Seconds between accepting a request and the move. Moving or fighting cancels it."))
                        .inCategory(CATEGORY))
                .value();
    }

    boolean on() {
        return on.get();
    }

    boolean closed(String world) {
        return closedWorlds.get().stream().anyMatch(world::equalsIgnoreCase);
    }

    Duration waitTime() {
        return Duration.ofSeconds(wait.get());
    }
}
