package net.ofatech.controlcore.application.hub;

import java.util.Optional;
import net.ofatech.controlcore.api.HubTrackingApi;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Tracked;

/** Tracking with one player's rights: players read and end their own, admins start and change it. */
record ActingTracking(TrackingService tracking, Acting who) implements HubTrackingApi {

    @Override
    public HubTrackingApi actingFor(PlayerId player) {
        return tracking.actingFor(player);
    }

    @Override
    public void track(PlayerId player, Tracked tracked) {
        if (who.admin()) {
            who.act(() -> tracking.track(player, tracked));
        }
    }

    @Override
    public void update(PlayerId player, String id, Tracked tracked) {
        if (who.admin()) {
            who.act(() -> tracking.update(player, id, tracked));
        }
    }

    @Override
    public void end(PlayerId player, String id) {
        if (who.own(player)) {
            who.act(() -> tracking.end(player, id));
        }
    }

    @Override
    public Optional<String> of(PlayerId player) {
        return who.own(player) ? tracking.of(player) : Optional.empty();
    }
}
