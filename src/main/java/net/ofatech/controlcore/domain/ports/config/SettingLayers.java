package net.ofatech.controlcore.domain.ports.config;

import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;

/**
 * The values stored per layer in {@code SettingLayers.json}: a value for each world, and one server default.
 * Player values keep living with the player's data, as before.
 *
 * @since API 2.23.0
 */
public interface SettingLayers extends OwnFiles {

    /**
     * The stored value of one layer of one setting, or empty when there is none.
     *
     * @param id the setting
     * @param layer the layer to read
     * @param world the world the value belongs to for a world layer, ignored otherwise
     * @return the stored value as text, or empty
     */
    Optional<String> get(SettingId id, SettingLayer layer, String world);

    /** Whether any world holds a value for this setting. */
    boolean hasWorldValue(SettingId id);

    /**
     * Stores a value in one layer. {@code true} when something changed and was saved, {@code false} when the
     * file could not be written and nothing was touched.
     */
    boolean put(SettingId id, SettingLayer layer, String world, String value);

    /**
     * Removes the stored value of one layer. {@code true} when something changed and was saved, {@code false}
     * when the file could not be written and nothing was removed.
     */
    boolean remove(SettingId id, SettingLayer layer, String world);

    /**
     * Every stored layer value, for example to list the worlds that have a value for a setting.
     */
    Map<SettingId, LayerValues> all();

    /**
     * Writes every change to disk now. {@code false} when that failed; the changes stay in memory for the next
     * try.
     */
    boolean flush();
}
