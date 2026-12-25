package net.ofatech.controlcore.application.hub;

import java.util.List;
import net.ofatech.controlcore.api.HubExtensionsApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubExtension;
import net.ofatech.controlcore.domain.result.Result;

/** Hub extensions with one player's rights: only admins change them. */
record ActingExtensions(HubExtensions extensions, Acting who) implements HubExtensionsApi {

    @Override
    public HubExtensionsApi actingFor(PlayerId player) {
        return extensions.actingFor(player);
    }

    @Override
    public Subscription register(String modId, int priority, HubExtension extension) {
        return who.admin() ? who.run(() -> extensions.register(modId, priority, extension)) : () -> {};
    }

    @Override
    public void unregister(String modId, String extensionId) {
        if (who.admin()) {
            who.act(() -> extensions.unregister(modId, extensionId));
        }
    }

    @Override
    public List<HubExtension> all() {
        return extensions.all();
    }

    @Override
    public List<HubExtension> of(String pageId) {
        return extensions.of(pageId);
    }

    @Override
    public boolean isEnabled(String extensionId) {
        return extensions.isEnabled(extensionId);
    }

    @Override
    public Result<Void> setEnabled(String extensionId, boolean enabled) {
        return who.admin()
                ? who.run(() -> extensions.setEnabled(extensionId, enabled))
                : ActingPlayers.forbidden("Hub", ActingPlayers.ADMINS);
    }
}
