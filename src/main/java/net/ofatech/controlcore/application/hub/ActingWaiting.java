package net.ofatech.controlcore.application.hub;

import java.util.List;
import net.ofatech.controlcore.api.HubWaitingApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.result.Result;

/** Waiting items with one player's rights: players read and answer their own, admins post them. */
record ActingWaiting(WaitingService waiting, Acting who) implements HubWaitingApi {

    @Override
    public HubWaitingApi actingFor(PlayerId player) {
        return waiting.actingFor(player);
    }

    @Override
    public Result<Void> post(PlayerId player, WaitingItem item) {
        return who.admin()
                ? who.run(() -> waiting.post(player, item))
                : ActingPlayers.forbidden("Hub", ActingPlayers.ADMINS);
    }

    @Override
    public Result<Void> update(PlayerId player, WaitingItem item) {
        return who.admin()
                ? who.run(() -> waiting.update(player, item))
                : ActingPlayers.forbidden("Hub", ActingPlayers.ADMINS);
    }

    @Override
    public void withdraw(PlayerId player, String itemId) {
        if (who.admin()) {
            who.act(() -> waiting.withdraw(player, itemId));
        }
    }

    @Override
    public List<WaitingItem> of(PlayerId player) {
        return who.own(player) ? waiting.of(player) : List.of();
    }

    @Override
    public Result<Void> answer(PlayerId player, String itemId, String answer) {
        return who.own(player)
                ? who.run(() -> waiting.answer(player, itemId, answer))
                : ActingPlayers.forbidden("Hub", ActingPlayers.OWN);
    }
}
