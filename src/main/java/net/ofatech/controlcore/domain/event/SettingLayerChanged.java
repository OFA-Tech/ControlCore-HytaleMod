package net.ofatech.controlcore.domain.event;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;

/**
 * A layer of a layered setting got a new value, or was removed. The old {@link SettingChanged} is still sent
 * for the player scope when the value in force for a player changes.
 * An unset layer reads as empty text; {@code oldPresent} and {@code newPresent} tell it apart from a layer set to empty text.
 *
 * @param id the setting, for example {@code homes:show-hints}
 * @param layer the layer that changed; never {@link SettingLayer#DEFAULT}, because a default never changes
 * @param world the world the value belongs to for a world layer, empty otherwise
 * @param player the player whose own value changed for a player layer, empty for world and server layers
 * @param oldValue the layer's previous value as text, or empty text when it had none
 * @param newValue the layer's new value as text, or empty text when it was removed
 * @since API 2.23.0
 */
public record SettingLayerChanged(
        SettingId id,
        SettingLayer layer,
        Optional<String> world,
        Optional<PlayerId> player,
        String oldValue,
        String newValue,
        boolean oldPresent,
        boolean newPresent)
        implements DomainEvent {

    /** For a change where empty text means the layer was not set. */
    public SettingLayerChanged(
            SettingId id,
            SettingLayer layer,
            Optional<String> world,
            Optional<PlayerId> player,
            String oldValue,
            String newValue) {
        this(id, layer, world, player, oldValue, newValue, !oldValue.isEmpty(), !newValue.isEmpty());
    }
}
