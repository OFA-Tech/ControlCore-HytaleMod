package net.ofatech.controlcore.application.slowdown;

import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class SlowdownSettings {

    private static final Text CATEGORY = Text.key("controlcore.settings.category.performance", "Performance");

    private final Setting<Boolean> on;
    private final Setting<Integer> below;
    private final Setting<Integer> above;
    private final Setting<Integer> viewMinimum;
    private final Setting<Boolean> spawning;

    public SlowdownSettings(SettingsRegistry settings) {
        this.on = settings.register(
                        SettingDefinition.server("controlcore", "slowdown-protection", SettingType.bool(), false)
                                .named(Text.key("controlcore.settings.slowdown.name", "Slowdown protection"))
                                .describedAs(
                                        Text.key(
                                                "controlcore.settings.slowdown.desc",
                                                "While the server lags, send less far (and, if asked, spawn no creatures), then put your own values back."))
                                .inCategory(CATEGORY))
                .value();
        this.below = settings.register(SettingDefinition.server(
                                "controlcore", "slowdown-below", SettingType.integer(1, 100), 65)
                        .named(Text.key(
                                "controlcore.settings.slowdown_below.name", "Act below (percent of the target TPS)"))
                        .describedAs(Text.key(
                                "controlcore.settings.slowdown_below.desc",
                                "Below this share of the world's own target TPS for a minute, one step is taken."))
                        .inCategory(CATEGORY))
                .value();
        this.above = settings.register(
                        SettingDefinition.server("controlcore", "slowdown-above", SettingType.integer(1, 100), 75)
                                .named(Text.key(
                                        "controlcore.settings.slowdown_above.name",
                                        "Restore above (percent of the target TPS)"))
                                .describedAs(Text.key(
                                        "controlcore.settings.slowdown_above.desc",
                                        "Above this share for five minutes, one step is taken back."))
                                .inCategory(CATEGORY))
                .value();
        this.viewMinimum = settings.register(SettingDefinition.server(
                                "controlcore", "slowdown-view-minimum", SettingType.integer(1, 64), 6)
                        .named(Text.key("controlcore.settings.slowdown_view_minimum.name", "Lowest view distance"))
                        .describedAs(Text.key(
                                "controlcore.settings.slowdown_view_minimum.desc",
                                "The view distance is never lowered under this many chunks."))
                        .inCategory(CATEGORY))
                .value();
        this.spawning = settings.register(SettingDefinition.server(
                                "controlcore", "slowdown-spawning", SettingType.bool(), false)
                        .named(Text.key("controlcore.settings.slowdown_spawning.name", "Also stop creature spawning"))
                        .describedAs(Text.key(
                                "controlcore.settings.slowdown_spawning.desc",
                                "Also stops spawn markers: camps and bosses stop too while the server lags."))
                        .inCategory(CATEGORY))
                .value();
        settings.require(
                SettingId.of("controlcore:slowdown-below"), value -> ordered(Integer.parseInt(value), above.get()));
        settings.require(
                SettingId.of("controlcore:slowdown-above"), value -> ordered(below.get(), Integer.parseInt(value)));
    }

    private static Result<Void> ordered(int below, int above) {
        return below < above
                ? Result.success()
                : Result.failure(Error.validation(
                        "Slowdown.Limits",
                        Text.key(
                                "controlcore.errors.slowdown.limits",
                                "\"Act below\" must be lower than \"Restore above\".")));
    }

    boolean on() {
        return on.get();
    }

    double below() {
        return below.get() / 100.0;
    }

    double above() {
        return above.get() / 100.0;
    }

    int viewMinimum() {
        return viewMinimum.get();
    }

    boolean spawning() {
        return spawning.get();
    }
}
