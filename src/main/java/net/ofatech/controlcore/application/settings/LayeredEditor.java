package net.ofatech.controlcore.application.settings;

import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.LayeredRead;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.result.Result;

/** The layers of layered player settings behind a settings editor. A wrapper must pass both methods on. */
public interface LayeredEditor {

    /** The world and server layers, or empty for a viewer who may not change them. */
    Optional<Layers> layers();

    /** Where a player's value in force comes from; empty when the setting is not layered or not shown. */
    Optional<LayeredRead> source(SettingId id, Optional<PlayerId> player);

    interface Layers {

        Map<String, String> worldValues(SettingId id);

        Optional<String> serverDefault(SettingId id);

        Result<SettingSnapshot> writeWorld(SettingId id, String world, String text);

        Result<SettingSnapshot> resetWorld(SettingId id, String world);

        Result<SettingSnapshot> writeServerDefault(SettingId id, String text);

        Result<SettingSnapshot> resetServerDefault(SettingId id);
    }
}
