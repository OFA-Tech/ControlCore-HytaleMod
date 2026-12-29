package net.ofatech.controlcore.application.automation;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.PlayerSession;
import net.ofatech.controlcore.api.SessionsApi;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Sessions with one player's rights: their own, or any when they may see the Players list. */
record ActingSessions(SessionService sessions, Acting who) implements SessionsApi {

    @Override
    public SessionsApi actingFor(PlayerId player) {
        return sessions.actingFor(player);
    }

    @Override
    public Optional<PlayerSession> find(PlayerId player) {
        return sees(player) ? sessions.find(Optional.of(who.who()), player) : Optional.empty();
    }

    @Override
    public Collection<PlayerSession> online() {
        return who.seesPlayers()
                ? sessions.online().stream()
                        .filter(session -> !sessions.concealed(who.who(), session.player()))
                        .toList()
                : List.of();
    }

    @Override
    public Optional<String> world(PlayerId player) {
        return sees(player) && !sessions.concealed(who.who(), player) ? sessions.world(player) : Optional.empty();
    }

    @Override
    public boolean inCombat(PlayerId player) {
        return sees(player) && !sessions.concealed(who.who(), player) && sessions.inCombat(player);
    }

    private boolean sees(PlayerId player) {
        return who.own(player) || who.seesPlayers();
    }
}
