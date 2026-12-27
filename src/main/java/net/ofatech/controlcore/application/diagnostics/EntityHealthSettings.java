package net.ofatech.controlcore.application.diagnostics;

import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

/** The {@code controlcore:entity-warning} setting: warn on the Health tab above this many entities in a world. */
public final class EntityHealthSettings {

    private static final Text CATEGORY = Text.key("controlcore.settings.category.performance", "Performance");

    private final Setting<Integer> warning;

    public EntityHealthSettings(SettingsRegistry settings) {
        this.warning = settings.register(SettingDefinition.server(
                                "controlcore", "entity-warning", SettingType.integer(1, Integer.MAX_VALUE), 5000)
                        .named(Text.key("controlcore.settings.entity_warning.name", "Entity warning"))
                        .describedAs(
                                Text.key(
                                        "controlcore.settings.entity_warning.desc",
                                        "Warn on the Health tab when a world has more entities than this. The default of 5,000 is a placeholder figure that has not been measured; replace it after a look in game."))
                        .inCategory(CATEGORY))
                .value();
    }

    int warning() {
        return warning.get();
    }
}
