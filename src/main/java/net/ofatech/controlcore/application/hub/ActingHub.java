package net.ofatech.controlcore.application.hub;

import java.util.Optional;
import java.util.concurrent.CompletionStage;
import net.ofatech.controlcore.api.HubApi;
import net.ofatech.controlcore.api.HubExtensionsApi;
import net.ofatech.controlcore.api.HubFavouritesApi;
import net.ofatech.controlcore.api.HubHomeApi;
import net.ofatech.controlcore.api.HubPagesApi;
import net.ofatech.controlcore.api.HubProfileApi;
import net.ofatech.controlcore.api.HubShortcutsApi;
import net.ofatech.controlcore.api.HubTrackingApi;
import net.ofatech.controlcore.api.HubUpcomingApi;
import net.ofatech.controlcore.api.HubWaitingApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.result.Result;

/** The hub with one player's rights; every section it hands out has them too. */
record ActingHub(HubApiService hub, Acting who) implements HubApi {

    @Override
    public HubApi actingFor(PlayerId player) {
        return hub.actingFor(player);
    }

    @Override
    public Result<Void> open(PlayerId player, String pageId) {
        return who.ownOrAdmin(player) ? hub.open(player, pageId) : forbidden();
    }

    @Override
    public void later(HubClick click, CompletionStage<HubReply> answer) {
        if (who.ownOrAdmin(click.player())) {
            hub.later(click, answer);
        } else {
            hub.refuseLater();
        }
    }

    @Override
    public Result<Void> refresh(PlayerId player) {
        return who.ownOrAdmin(player) ? hub.refresh(player) : forbidden();
    }

    @Override
    public Result<Void> close(PlayerId player) {
        return who.ownOrAdmin(player) ? hub.close(player) : forbidden();
    }

    @Override
    public Optional<String> openPage(PlayerId player) {
        return who.ownOrAdmin(player) ? hub.openPage(player) : Optional.empty();
    }

    @Override
    public HubPagesApi pages() {
        return hub.pages().actingFor(who.who());
    }

    @Override
    public HubExtensionsApi extensions() {
        return hub.extensions().actingFor(who.who());
    }

    @Override
    public HubHomeApi home() {
        return hub.home().actingFor(who.who());
    }

    @Override
    public HubProfileApi profile() {
        return hub.profile().actingFor(who.who());
    }

    @Override
    public HubShortcutsApi shortcuts() {
        return hub.shortcuts().actingFor(who.who());
    }

    @Override
    public HubFavouritesApi favourites() {
        return hub.favourites().actingFor(who.who());
    }

    @Override
    public HubWaitingApi waiting() {
        return hub.waiting().actingFor(who.who());
    }

    @Override
    public HubTrackingApi tracking() {
        return hub.tracking().actingFor(who.who());
    }

    @Override
    public HubUpcomingApi upcoming() {
        return hub.upcoming().actingFor(who.who());
    }

    private static Result<Void> forbidden() {
        return ActingPlayers.forbidden("Hub", ActingPlayers.OWN_OR_ADMIN);
    }
}
