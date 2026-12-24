package net.ofatech.controlcore.fakes;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.ofatech.controlcore.domain.model.ControlPanelContent;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.ServerSettings;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.result.Result;

public final class RecordingControlPanelView implements ControlPanelView {

    public record Opened(PlayerId player, ServerSettings server) {}

    public final List<Opened> opened = new CopyOnWriteArrayList<>();
    public final List<PlayerId> refreshed = new CopyOnWriteArrayList<>();
    public final List<PlayerId> timesShown = new CopyOnWriteArrayList<>();
    public volatile ControlPanelContent lastContent;
    public volatile ControlPanelRequest lastRequest;
    public volatile ControlPanelTab lastTab;
    private final Map<PlayerId, Listener> listeners = new ConcurrentHashMap<>();

    @Override
    public Result<Void> open(
            PlayerId player,
            ControlPanelRequest request,
            ControlPanelContent content,
            ControlPanelTab start,
            Listener listener) {
        opened.add(new Opened(player, content.server()));
        lastContent = content;
        lastRequest = request;
        listeners.put(player, listener);
        lastTab = start;
        listener.shown(start);
        return Result.success();
    }

    @Override
    public void refresh(PlayerId player) {
        refreshed.add(player);
    }

    @Override
    public void showTimesLeft(PlayerId player) {
        timesShown.add(player);
    }

    @Override
    public void close(PlayerId player) {
        dismiss(player);
    }

    public Listener listener(PlayerId player) {
        return listeners.get(player);
    }

    public void choose(PlayerId player, ControlPanelTab tab) {
        listeners.get(player).shown(tab);
    }

    public void dismiss(PlayerId player) {
        listeners.remove(player).closed();
    }

    public List<PlayerId> players() {
        return opened.stream().map(Opened::player).toList();
    }
}
