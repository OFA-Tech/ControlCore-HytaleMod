package net.ofatech.controlcore.application.players;

import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

public final class MessageSettings {

    private static final Text CATEGORY = Text.key("controlcore.settings.category.social", "Messages");

    private final Setting<Boolean> messages;
    private final Setting<Boolean> ignoreHidesChat;

    public MessageSettings(SettingsRegistry settings) {
        this.messages = settings.register(
                        SettingDefinition.server("controlcore", "private-messages", SettingType.bool(), true)
                                .named(Text.key("controlcore.settings.private_messages.name", "Private messages"))
                                .describedAs(Text.key(
                                        "controlcore.settings.private_messages.desc",
                                        "Players can send each other private messages."))
                                .inCategory(CATEGORY))
                .value();
        this.ignoreHidesChat = settings.register(SettingDefinition.server(
                                "controlcore", "ignore-hides-chat", SettingType.bool(), true)
                        .named(Text.key("controlcore.settings.ignore_hides_chat.name", "Ignore hides public chat"))
                        .describedAs(Text.key(
                                "controlcore.settings.ignore_hides_chat.desc",
                                "A player also stops seeing the public chat of players they ignore."))
                        .inCategory(CATEGORY))
                .value();
    }

    boolean messages() {
        return messages.get();
    }

    boolean ignoreHidesChat() {
        return ignoreHidesChat.get();
    }
}
