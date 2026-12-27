package net.ofatech.controlcore.domain.model.settings;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * The effective value of a layered setting and where it comes from, returned by {@code SettingsLayers.read}.
 *
 * @param id the setting, for example {@code homes:show-hints}
 * @param value the effective value as text, in the form {@link SettingType#format(Object)} writes
 * @param layer the layer the value comes from: the player, a world, the server default, or the definition's
 *     default
 * @param world the world the value was read for, empty when no world layer was consulted
 * @since API 2.23.0
 */
public record LayeredRead(SettingId id, String value, SettingLayer layer, Optional<String> world) {

    public LayeredRead {
        Guard.notNull(id, "id");
        Guard.notNull(value, "value");
        Guard.notNull(layer, "layer");
        world = world == null ? Optional.empty() : world;
    }
}
