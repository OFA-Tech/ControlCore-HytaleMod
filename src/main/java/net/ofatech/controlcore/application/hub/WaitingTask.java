package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.time.Duration;
import net.ofatech.controlcore.application.component.ModTask;
import net.ofatech.controlcore.application.component.TaskSchedule;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.ports.game.Players;

/**
 * Reading a player's items lets the old ones run out, so mods hear of it without anybody looking. An open Home gets the
 * new times.
 */
@AutoService(ModTask.class)
public final class WaitingTask implements ModTask {

    private final Players players;
    private final WaitingService waiting;
    private final HubSessions sessions;
    private final ControlPanelView view;

    public WaitingTask(Players players, WaitingService waiting, HubSessions sessions, ControlPanelView view) {
        this.sessions = sessions;
        this.view = view;
        this.players = players;
        this.waiting = waiting;
    }

    @Override
    public TaskSchedule schedule() {
        return TaskSchedule.every(Duration.ofSeconds(30));
    }

    @Override
    public void run() {
        players.online().forEach(player -> {
            waiting.of(player.id());
            if (sessions.openPage(player.id()).filter(HubSession.HOME::equals).isPresent()) {
                view.showTimesLeft(player.id());
            }
        });
    }
}
