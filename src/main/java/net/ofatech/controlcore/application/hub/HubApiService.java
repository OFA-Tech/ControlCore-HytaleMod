package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.api.HubApi;
import net.ofatech.controlcore.application.controlpanel.ControlPanelService;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(HubApi.class)
public final class HubApiService implements HubApi {

    private final ControlPanelService panel;
    private final ControlPanelView view;
    private final HubSessions sessions;

    public HubApiService(ControlPanelService panel, ControlPanelView view, HubSessions sessions) {
        this.panel = panel;
        this.view = view;
        this.sessions = sessions;
    }

    @Override
    public Result<Void> open(PlayerId player, String pageId) {
        return panel.openPage(Guard.notNull(player, "player"), Guard.notNull(pageId, "pageId"));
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

    private static Result<Void> notOpen() {
        return Result.failure(Error.notFound(
                "Hub.NotOpen",
                Text.key("controlcore.errors.hub.not_open", "That player does not have the panel open.")));
    }
}
