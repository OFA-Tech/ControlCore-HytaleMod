package net.ofatech.controlcore.application.hub;

import java.util.List;
import net.ofatech.controlcore.api.HubUpcomingApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Upcoming;
import net.ofatech.controlcore.domain.result.Result;

/** "Coming up" with one player's rights: players read their own list, admins post and withdraw. */
record ActingUpcoming(UpcomingService upcoming, Acting who) implements HubUpcomingApi {

    @Override
    public HubUpcomingApi actingFor(PlayerId player) {
        return upcoming.actingFor(player);
    }

    @Override
    public Result<Void> post(Upcoming entry) {
        return who.admin() ? who.run(() -> upcoming.post(entry)) : ActingPlayers.forbidden("Hub", ActingPlayers.ADMINS);
    }

    @Override
    public Result<Void> post(PlayerId player, Upcoming entry) {
        return who.admin()
                ? who.run(() -> upcoming.post(player, entry))
                : ActingPlayers.forbidden("Hub", ActingPlayers.ADMINS);
    }

    @Override
    public void withdraw(String id) {
        if (who.admin()) {
            who.act(() -> upcoming.withdraw(id));
        }
    }

    @Override
    public void withdraw(PlayerId player, String id) {
        if (who.admin()) {
            who.act(() -> upcoming.withdraw(player, id));
        }
    }

    @Override
    public List<Upcoming> of(PlayerId player) {
        return who.own(player) ? upcoming.of(player) : List.of();
    }
}
