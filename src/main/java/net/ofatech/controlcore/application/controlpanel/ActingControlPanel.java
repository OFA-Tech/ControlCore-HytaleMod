package net.ofatech.controlcore.application.controlpanel;

import net.ofatech.controlcore.api.ControlPanelApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/** The panel with one player's rights. */
record ActingControlPanel(ControlPanelService panel, Acting who) implements ControlPanelApi {

    @Override
    public ControlPanelApi actingFor(PlayerId player) {
        return panel.actingFor(player);
    }

    @Override
    public boolean isAvailable() {
        return panel.isAvailable();
    }

    @Override
    public Result<Void> open(PlayerId player, ControlPanelRequest request) {
        return who.ownOrAdmin(player)
                ? panel.open(player, request)
                : ActingPlayers.forbidden("ControlPanel", ActingPlayers.OWN_OR_ADMIN);
    }

    @Override
    public Result<Void> openForMod(PlayerId player, String modId) {
        return who.ownOrAdmin(player)
                ? panel.openForMod(player, modId)
                : ActingPlayers.forbidden("ControlPanel", ActingPlayers.OWN_OR_ADMIN);
    }
}
