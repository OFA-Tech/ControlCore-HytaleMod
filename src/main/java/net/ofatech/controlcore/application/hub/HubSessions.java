package net.ofatech.controlcore.application.hub;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.HubPageClosed;
import net.ofatech.controlcore.domain.event.HubPageOpened;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.PlayerData;

/** Which page each player has open, and the one they used last. */
public final class HubSessions {

    private static final String LAST_PAGE = "hub:last-page";

    private record Shown(ControlPanelView.Listener panel, String page) {}

    private final EventPublisher publisher;
    private final PlayerData data;
    private final Map<PlayerId, Shown> open = new HashMap<>();

    public HubSessions(EventPublisher publisher, PlayerData data) {
        this.publisher = publisher;
        this.data = data;
    }

    public synchronized Optional<String> openPage(PlayerId player) {
        return Optional.ofNullable(open.get(player)).map(Shown::page);
    }

    public Optional<ControlPanelTab> lastPage(PlayerId player) {
        return data.get(player, LAST_PAGE).flatMap(HubMenu::tab);
    }

    /** Follows one panel. It may close and be shown again, as key detection does. */
    public ControlPanelView.Listener follow(PlayerId player) {
        return new ControlPanelView.Listener() {
            @Override
            public void shown(ControlPanelTab tab) {
                show(player, new Shown(this, HubMenu.id(tab)));
            }

            @Override
            public void closed() {
                // A panel that was replaced may close after the new one was shown.
                end(player, this);
            }
        };
    }

    public void forget(PlayerId player) {
        end(player, null);
    }

    private void show(PlayerId player, Shown now) {
        Shown before;
        synchronized (this) {
            before = open.put(player, now);
        }
        if (before != null && before.page().equals(now.page())) {
            return;
        }
        data.put(player, LAST_PAGE, now.page());
        if (before != null) {
            publisher.publish(new HubPageClosed(player, before.page()));
        }
        publisher.publish(new HubPageOpened(player, now.page()));
    }

    private void end(PlayerId player, ControlPanelView.Listener panel) {
        Shown before;
        synchronized (this) {
            before = open.get(player);
            if (before == null || (panel != null && before.panel() != panel)) {
                return;
            }
            open.remove(player);
        }
        publisher.publish(new HubPageClosed(player, before.page()));
    }
}
