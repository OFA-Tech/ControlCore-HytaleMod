package net.ofatech.controlcore.application.hub;

import java.util.List;
import net.ofatech.controlcore.api.HubProfileApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.ProfileFacts;
import net.ofatech.controlcore.domain.result.Result;

/** Profile facts with one player's rights. */
record ActingProfile(ProfileFactsService profile, Acting who) implements HubProfileApi {

    @Override
    public HubProfileApi actingFor(PlayerId player) {
        return profile.actingFor(player);
    }

    @Override
    public Subscription register(String modId, int priority, ProfileFacts facts) {
        return who.admin() ? who.run(() -> profile.register(modId, priority, facts)) : () -> {};
    }

    @Override
    public void unregister(String modId, String factsId) {
        if (who.admin()) {
            who.act(() -> profile.unregister(modId, factsId));
        }
    }

    @Override
    public Result<List<HubElement>> content(PlayerId viewer, PlayerId shown) {
        return who.own(viewer) ? profile.content(viewer, shown) : ActingPlayers.forbidden("Hub", ActingPlayers.OWN);
    }
}
