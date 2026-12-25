package net.ofatech.controlcore.application.controlpanel;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.application.keymaps.KeymapRegistry;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.keys.KeyBinds;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.Messenger;

/** Tells a player once, in chat, how to open the panel without typing. */
@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class PanelHintOnJoin implements ModEventHandler<PlayerJoined> {

    private static final SettingId OPEN = SettingId.of("controlcore:open-preferences");

    private final ControlPanelSettings settings;
    private final KeymapRegistry keymaps;
    private final Messenger messenger;
    private final Texts texts;

    public PanelHintOnJoin(ControlPanelSettings settings, KeymapRegistry keymaps, Messenger messenger, Texts texts) {
        this.settings = settings;
        this.keymaps = keymaps;
        this.messenger = messenger;
        this.texts = texts;
    }

    @Override
    public Class<PlayerJoined> eventType() {
        return PlayerJoined.class;
    }

    @Override
    public void handle(PlayerJoined event) {
        PlayerId player = event.player().id();
        if (!settings.panelEnabled() || settings.hintDone(player)) {
            return;
        }
        Translator tr = texts.forPlayer(Optional.of(player));
        KeyBinds keys = keymaps.keysFor(OPEN, player);
        messenger.send(
                player,
                keys.combos().isEmpty()
                        ? tr.t("controlcore.panel.hint.no_key")
                        : tr.t("controlcore.panel.hint.key", "keys", keys));
        settings.markHintDone(player);
    }
}
