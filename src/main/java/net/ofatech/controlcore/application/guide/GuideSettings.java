package net.ofatech.controlcore.application.guide;

import java.util.List;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

/** The admin's switch for one mod's chapters. */
public final class GuideSettings {

    private final Setting<List<String>> offMods;

    public GuideSettings(SettingsRegistry settings) {
        this.offMods = settings.register(SettingDefinition.server(
                                "controlcore", "guide-off-mods", SettingType.textList(200, 128), List.<String>of())
                        .named(Text.key(
                                "controlcore.settings.guide_off_mods.name", "Mods whose Guide chapters are off"))
                        .describedAs(
                                Text.key(
                                        "controlcore.settings.guide_off_mods.desc",
                                        "Mod ids, separated by commas. The Guide does not list or find the chapters of the mods listed here. What players unlocked and bookmarked stays saved."))
                        .inCategory(Text.key("controlcore.settings.category.guide", "Guide")))
                .value();
    }

    boolean off(String modId) {
        return offMods.get().stream().anyMatch(id -> id.strip().equalsIgnoreCase(modId.strip()));
    }
}
