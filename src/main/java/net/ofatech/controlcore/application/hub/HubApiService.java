package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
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
import net.ofatech.controlcore.application.controlpanel.ControlPanelService;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(HubApi.class)
public final class HubApiService implements HubApi {

    private final ControlPanelService panel;
    private final ControlPanelView view;
    private final HubSessions sessions;
    private final HubPages pages;
    private final WaitingService waiting;
    private final HomePage home;
    private final ProfileFactsService profiles;
    private final HubShortcuts shortcuts;
    private final FavouriteService favourites;
    private final TrackingService tracking;
    private final UpcomingService upcoming;

    private final ActingPlayers acting;

    public HubApiService(
            ControlPanelService panel,
            ControlPanelView view,
            HubSessions sessions,
            HubPages pages,
            WaitingService waiting,
            HomePage home,
            ProfileFactsService profiles,
            ShortcutService shortcuts,
            PlayerDirectory directory,
            FavouriteService favourites,
            TrackingService tracking,
            UpcomingService upcoming,
            ActingPlayers acting) {
        this.upcoming = upcoming;
        this.acting = acting;
        this.tracking = tracking;
        this.favourites = favourites;
        this.shortcuts = new HubShortcuts(shortcuts, directory, Optional.empty());
        this.home = home;
        this.profiles = profiles;
        this.waiting = waiting;
        this.pages = pages;
        this.panel = panel;
        this.view = view;
        this.sessions = sessions;
    }

    @Override
    public HubApi actingFor(PlayerId player) {
        return new ActingHub(this, acting.of(player));
    }

    @Override
    public Result<Void> open(PlayerId player, String pageId) {
        return panel.openPage(Guard.notNull(player, "player"), Guard.notNull(pageId, "pageId"));
    }

    @Override
    public void later(HubClick click, CompletionStage<HubReply> answer) {
        pages.later().later(click, answer);
    }

    void refuseLater() {
        pages.later().refuse("the click is another player's");
    }

    @Override
    public Result<Void> refresh(PlayerId player) {
        if (openPage(player).isEmpty()) {
            return notOpen();
        }
        view.refresh(player);
        return Result.success();
    }

    @Override
    public Result<Void> close(PlayerId player) {
        if (openPage(player).isEmpty()) {
            return notOpen();
        }
        view.close(player);
        return Result.success();
    }

    @Override
    public Optional<String> openPage(PlayerId player) {
        return sessions.openPage(Guard.notNull(player, "player"));
    }

    @Override
    public HubPagesApi pages() {
        return pages;
    }

    @Override
    public HubExtensionsApi extensions() {
        return pages.extensions();
    }

    @Override
    public HubHomeApi home() {
        return home;
    }

    @Override
    public HubProfileApi profile() {
        return profiles;
    }

    @Override
    public HubShortcutsApi shortcuts() {
        return shortcuts;
    }

    @Override
    public HubFavouritesApi favourites() {
        return favourites;
    }

    @Override
    public HubWaitingApi waiting() {
        return waiting;
    }

    @Override
    public HubTrackingApi tracking() {
        return tracking;
    }

    @Override
    public HubUpcomingApi upcoming() {
        return upcoming;
    }

    private static Result<Void> notOpen() {
        return Result.failure(Error.notFound(
                "Hub.NotOpen",
                Text.key("controlcore.errors.hub.not_open", "That player does not have the panel open.")));
    }
}
