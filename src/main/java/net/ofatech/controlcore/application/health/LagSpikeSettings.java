package net.ofatech.controlcore.application.health;

import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

/** The {@code controlcore:health-history}, {@code controlcore:lag-spike-tps} and {@code controlcore:lag-spike-tick-millis} settings. */
public final class LagSpikeSettings {

    private static final Text CATEGORY = Text.key("controlcore.settings.category.performance", "Performance");

    final Setting<Boolean> history;
    private final Setting<Integer> lagSpikeTps;
    private final Setting<Integer> lagSpikeTickMillis;

    public LagSpikeSettings(SettingsRegistry settings) {
        this.history = settings.register(
                        SettingDefinition.server("controlcore", "health-history", SettingType.bool(), true)
                                .named(Text.key("controlcore.settings.health_history.name", "Health history"))
                                .describedAs(
                                        Text.key(
                                                "controlcore.settings.health_history.desc",
                                                "Whether ControlCore records lag-spike history for each world. When off, nothing is recorded and the Health tab says so."))
                                .inCategory(CATEGORY))
                .value();
        this.lagSpikeTps = settings.register(
                        SettingDefinition.server("controlcore", "lag-spike-tps", SettingType.integer(1, 60), 15)
                                .named(Text.key("controlcore.settings.lag_spike_tps.name", "Lag spike TPS"))
                                .describedAs(
                                        Text.key(
                                                "controlcore.settings.lag_spike_tps.desc",
                                                "A world is in a lag spike while its TPS is below this. The default of 15 is on a 30 TPS world; change it after a look in game."))
                                .inCategory(CATEGORY))
                .value();
        this.lagSpikeTickMillis = settings.register(SettingDefinition.server(
                                "controlcore", "lag-spike-tick-millis", SettingType.integer(1, 60000), 250)
                        .named(Text.key(
                                "controlcore.settings.lag_spike_tick_millis.name", "Lag spike tick milliseconds"))
                        .describedAs(
                                Text.key(
                                        "controlcore.settings.lag_spike_tick_millis.desc",
                                        "A world is in a lag spike while its slowest tick is above this many milliseconds. The default of 250 ms is a quarter second; change it after a look in game."))
                        .inCategory(CATEGORY))
                .value();
    }

    boolean historyOn() {
        return history.get();
    }

    int lagSpikeTps() {
        return lagSpikeTps.get();
    }

    int lagSpikeTickMillis() {
        return lagSpikeTickMillis.get();
    }
}
