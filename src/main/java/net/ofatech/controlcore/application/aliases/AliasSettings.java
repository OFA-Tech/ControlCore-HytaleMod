package net.ofatech.controlcore.application.aliases;

import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

/** The {@code controlcore:aliases-max} setting: how many command aliases there may be. */
public final class AliasSettings {

    private final Setting<Integer> max;

    public AliasSettings(SettingsRegistry settings) {
        this.max = settings.register(
                        SettingDefinition.server("controlcore", "aliases-max", SettingType.integer(1, 500), 50)
                                .named(Text.key("controlcore.settings.aliases_max.name", "Command aliases"))
                                .describedAs(Text.key(
                                        "controlcore.settings.aliases_max.desc",
                                        "How many command aliases admins can have at once."))
                                .inCategory(Text.key("controlcore.settings.category.performance", "Performance")))
                .value();
    }

    int max() {
        return max.get();
    }
}
