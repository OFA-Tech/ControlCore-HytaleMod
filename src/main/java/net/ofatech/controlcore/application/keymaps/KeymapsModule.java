package net.ofatech.controlcore.application.keymaps;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.application.controlpanel.ControlPanelService;
import net.ofatech.controlcore.domain.model.keys.Key;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.PlayerInput;

@AutoService(FeatureModule.class)
public final class KeymapsModule implements FeatureModule {

    static final String OPEN_PREFERENCES = "open-preferences";

    private final KeymapRegistry keymaps;
    private final KeyDetector detector;
    private final KeyDetectSettings detectSettings;
    private final PlayerInput input;
    private final ControlPanelService panel;

    public KeymapsModule(
            KeymapRegistry keymaps,
            KeyDetector detector,
            PlayerInput input,
            KeyDetectSettings detectSettings,
            ControlPanelService panel) {
        this.keymaps = keymaps;
        this.detector = detector;
        this.detectSettings = detectSettings;
        this.input = input;
        this.panel = panel;
    }

    @Override
    public void setup(ModuleContext context) {
        keymaps.loadCustom();
        detectSettings.register();
        keymaps.register(KeyAction.of("controlcore", OPEN_PREFERENCES)
                .displayName(Text.key("controlcore.keys.actions.open_preferences.name", "Open ControlCore"))
                .describedAs(Text.key(
                        "controlcore.keys.actions.open_preferences.desc",
                        "Opens the control panel: every tab you may use, or your preferences and key bindings."))
                .onPress(player -> panel.openBestFor(player)
                        .onFailure(error -> context.log()
                                .warn("Could not open the control panel for " + player + " with its key: "
                                        + error.code())))
                .defaultKeys(Key.CTRL, Key.F));
    }

    @Override
    public void start(ModuleContext context) {
        input.listen(detector);
    }

    @Override
    public void shutdown() {
        input.stop();
    }
}
