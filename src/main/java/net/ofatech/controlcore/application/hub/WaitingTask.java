package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.time.Duration;
import net.ofatech.controlcore.application.component.ModTask;
import net.ofatech.controlcore.application.component.TaskSchedule;
import net.ofatech.controlcore.domain.ports.game.Players;

/** Reading a player's items lets the old ones run out, so mods hear of it without anybody looking. */
@AutoService(ModTask.class)
public final class WaitingTask implements ModTask {

    private final Players players;
    private final WaitingService waiting;

    public WaitingTask(Players players, WaitingService waiting) {
        this.players = players;
        this.waiting = waiting;
    }

    @Override
    public TaskSchedule schedule() {
        return TaskSchedule.every(Duration.ofSeconds(30));
    }

    @Override
    public void run() {
        players.online().forEach(player -> waiting.of(player.id()));
    }
}
