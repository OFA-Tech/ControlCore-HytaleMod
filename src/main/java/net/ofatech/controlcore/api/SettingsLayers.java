package net.ofatech.controlcore.api;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.LayeredRead;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The layers of a player setting that opts in with {@link SettingDefinition#layered()}: the player's own
 * value, then a value for the world the player is in, then a server default for everyone, then the definition's
 * default. Get it with {@link SettingsApi#layers()}.
 *
 * <p>World and server layers are changed through this section with the full rights of the console, like the
 * other settings operations. A player, including through {@link SettingsApi#actingFor(PlayerId)}, never writes
 * a world or server layer. The player layer keeps the same view and edit rules as every other preference.
 *
 * <p>Reading a layered value every tick is not advised: for now each read asks which world the player is in.
 *
 * @since API 2.23.0
 */
public interface SettingsLayers {

    /**
     * Reads the effective value of one setting and where it comes from.
     *
     * @param id the setting, for example {@code homes:show-hints}
     * @param player whose value to read for a player setting; empty reads the world, server default and default
     * @param world the world to read the world layer for; empty uses the world the player is in, and is skipped
     *     when there is no player
     * @return the effective value and its source layer, or {@code Settings.UnknownSetting}
     * @since API 2.23.0
     */
    Result<LayeredRead> read(SettingId id, Optional<PlayerId> player, Optional<String> world);

    /**
     * Parses and stores a value in the world layer of one setting, for every player in that world.
     *
     * @param id the setting
     * @param world the world whose default to change; not blank
     * @param text the new value as text, for example {@code 5} or {@code true}
     * @return the new snapshot, or the error {@code Settings.UnknownSetting}, {@code Settings.InvalidValue} or
     *     {@code Settings.NotLayered}
     * @since API 2.23.0
     */
    Result<SettingSnapshot> writeWorld(SettingId id, String world, String text);

    /**
     * Removes the world layer of one setting for one world.
     *
     * @param id the setting
     * @param world the world whose default to remove; not blank
     * @return the new snapshot, or the error {@code Settings.UnknownSetting} or {@code Settings.NotLayered}
     * @since API 2.23.0
     */
    Result<SettingSnapshot> resetWorld(SettingId id, String world);

    /**
     * Parses and stores the server default of one player setting: the value players get when they have neither
     * their own value nor a value for their world.
     *
     * @param id the setting
     * @param text the new value as text, for example {@code 5} or {@code true}
     * @return the new snapshot, or the error {@code Settings.UnknownSetting}, {@code Settings.InvalidValue} or
     *     {@code Settings.NotLayered}
     * @since API 2.23.0
     */
    Result<SettingSnapshot> writeServerDefault(SettingId id, String text);

    /**
     * Removes the server default of one player setting.
     *
     * @param id the setting
     * @return the new snapshot, or the error {@code Settings.UnknownSetting} or {@code Settings.NotLayered}
     * @since API 2.23.0
     */
    Result<SettingSnapshot> resetServerDefault(SettingId id);
}
