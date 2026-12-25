package net.ofatech.controlcore.application.hud;

import java.util.List;
import net.ofatech.controlcore.api.HudApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hud.HudElement;
import net.ofatech.controlcore.domain.model.hud.HudPart;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.result.Result;

/** The HUD with one player's rights. */
record ActingHud(HudService hud, Acting who) implements HudApi {

    @Override
    public HudApi actingFor(PlayerId player) {
        return hud.actingFor(player);
    }

    @Override
    public Result<HudElement> register(HudElement element) {
        return who.admin()
                ? who.run(() -> hud.register(element))
                : ActingPlayers.forbidden("Hud", ActingPlayers.ADMINS);
    }

    @Override
    public List<HudElement> elements() {
        return hud.elements();
    }

    @Override
    public boolean isVisible(PlayerId player, SettingId id) {
        return hud.isVisible(player, id);
    }

    @Override
    public boolean isVisible(PlayerId player, HudPart part) {
        return hud.isVisible(player, part);
    }

    @Override
    public boolean isHidden(PlayerId player) {
        return hud.isHidden(player);
    }

    @Override
    public void setHidden(PlayerId player, boolean hidden) {
        if (who.ownOrAdmin(player)) {
            who.act(() -> hud.setHidden(player, hidden));
        }
    }
}
