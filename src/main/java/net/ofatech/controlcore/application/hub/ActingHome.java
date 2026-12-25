package net.ofatech.controlcore.application.hub;

import java.util.List;
import net.ofatech.controlcore.api.HubHomeApi;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HomeCard;

/** Home cards with one player's rights. */
record ActingHome(HomePage home, Acting who) implements HubHomeApi {

    @Override
    public HubHomeApi actingFor(PlayerId player) {
        return home.actingFor(player);
    }

    @Override
    public Subscription register(String modId, int priority, HomeCard card) {
        return who.admin() ? who.run(() -> home.register(modId, priority, card)) : () -> {};
    }

    @Override
    public void unregister(String modId, String cardId) {
        if (who.admin()) {
            who.act(() -> home.unregister(modId, cardId));
        }
    }

    @Override
    public List<HomeCard> visibleTo(PlayerId player) {
        return who.ownOrAdmin(player) ? home.visibleTo(player) : List.of();
    }
}
