package net.ofatech.controlcore.application.hub;

import java.util.List;
import net.ofatech.controlcore.api.HubPagesApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.result.Result;

/** Hub pages with one player's rights. */
record ActingPages(HubPages pages, Acting who) implements HubPagesApi {

    @Override
    public HubPagesApi actingFor(PlayerId player) {
        return pages.actingFor(player);
    }

    @Override
    public Subscription register(String modId, int priority, HubPage page) {
        return who.admin() ? who.run(() -> pages.register(modId, priority, page)) : () -> {};
    }

    @Override
    public void unregister(String modId, String pageId) {
        if (who.admin()) {
            who.act(() -> pages.unregister(modId, pageId));
        }
    }

    @Override
    public List<HubPage> all() {
        return pages.all();
    }

    @Override
    public List<HubPage> visibleTo(PlayerId player) {
        return who.ownOrAdmin(player) ? pages.visibleTo(player) : List.of();
    }

    @Override
    public Result<List<HubElement>> content(PlayerId player, String pageId) {
        return who.ownOrAdmin(player)
                ? pages.content(player, pageId)
                : ActingPlayers.forbidden("Hub", ActingPlayers.OWN_OR_ADMIN);
    }

    @Override
    public boolean isEnabled(String pageId) {
        return pages.isEnabled(pageId);
    }

    @Override
    public Result<Void> setEnabled(String pageId, boolean enabled) {
        return admin(() -> pages.setEnabled(pageId, enabled));
    }

    @Override
    public boolean isPinned(String pageId) {
        return pages.isPinned(pageId);
    }

    @Override
    public Result<Void> setPinned(String pageId, boolean pinned) {
        return admin(() -> pages.setPinned(pageId, pinned));
    }

    @Override
    public Result<Void> setOrder(String pageId, int order) {
        return admin(() -> pages.setOrder(pageId, order));
    }

    private Result<Void> admin(java.util.function.Supplier<Result<Void>> change) {
        return who.admin() ? who.run(change) : ActingPlayers.forbidden("Hub", ActingPlayers.ADMINS);
    }
}
