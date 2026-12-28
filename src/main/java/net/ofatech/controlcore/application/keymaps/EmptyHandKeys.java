package net.ofatech.controlcore.application.keymaps;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.keys.KeySignal;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.EmptyHandInput;
import net.ofatech.controlcore.domain.ports.game.InputProbe;

@AutoService(FeatureModule.class)
public final class EmptyHandKeys implements FeatureModule {

    static final String ID = "controlcore:empty-hand-keys";

    private final Setting<Boolean> enabled;
    private final EmptyHandInput input;

    private final KeymapRegistry keymaps;
    private final InputProbe probe;

    public EmptyHandKeys(SettingsRegistry settings, EmptyHandInput input, KeymapRegistry keymaps, InputProbe probe) {
        this.input = input;
        this.keymaps = keymaps;
        this.probe = probe;
        this.enabled = settings.register(SettingDefinition.server(
                                "controlcore", "empty-hand-keys", SettingType.bool(), true)
                        .named(Text.key(
                                "controlcore.settings.empty_hand_keys.name", "Report every key with an empty hand"))
                        .describedAs(Text.key(
                                "controlcore.settings.empty_hand_keys.desc",
                                "Right click, abilities 1 to 4 and dodge reach the server even when the hand or held"
                                        + " item has no use for them, so they can be bound. They still do nothing unless"
                                        + " bound. Turn off if another mod changes the empty hand.")))
                .value();
    }

    /** A charging key blocks attack and use while held, so only one that is waited for charges. */
    private boolean charges(PlayerId player, KeySignal signal) {
        return switch (signal) {
            case ABILITY_1, ABILITY_2, ABILITY_3, ABILITY_4 ->
                probe.isOn(player) || keymaps.waitsForRelease(player, signal);
            default -> false;
        };
    }

    @Override
    public void start(ModuleContext context) {
        input.chargeWhen(this::charges);
        input.reportAllKeys(enabled.get());
        enabled.onChange(event -> input.reportAllKeys(enabled.get()));
    }
}
