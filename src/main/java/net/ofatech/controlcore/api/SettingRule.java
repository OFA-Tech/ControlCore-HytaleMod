package net.ofatech.controlcore.api;

import net.ofatech.controlcore.domain.result.Result;

/**
 * A check a mod puts on a setting, asked before a new value is kept. Register it with
 * {@link SettingsApi#require(net.ofatech.controlcore.domain.model.settings.SettingId, SettingRule)}.
 *
 * <p>The rule runs for every way of changing the setting: the control panel, the commands, {@link SettingsApi#write}
 * and {@link Setting#set}, and for a reset (with the default value). It may read other settings, for example to
 * check that this value is lower than the one of another setting, with {@link SettingsApi#read} or
 * {@link Setting#get()}; it must not change any setting, and it should be quick, since a player waits for it.
 *
 * @since API 2.18.0
 */
@FunctionalInterface
public interface SettingRule {

    /**
     * Decides whether a new value may be kept.
     *
     * @param value the new value as text, in the form the setting's type writes, for example {@code 12}, {@code true}
     *     or {@code red}
     * @return success to keep it, or a failure whose message is shown to whoever tried the change, for example
     *     {@code Error.validation("Homes.TooHigh", Text.key("homes.errors.too_high", "Must be lower than the maximum."))}
     */
    Result<Void> check(String value);
}
