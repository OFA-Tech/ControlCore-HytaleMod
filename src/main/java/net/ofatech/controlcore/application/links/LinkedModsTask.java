package net.ofatech.controlcore.application.links;

import com.google.auto.service.AutoService;
import java.time.Duration;
import net.ofatech.controlcore.application.component.ModTask;
import net.ofatech.controlcore.application.component.TaskSchedule;

@AutoService(ModTask.class)
public final class LinkedModsTask implements ModTask {

    private final LinksService links;

    public LinkedModsTask(LinksService links) {
        this.links = links;
    }

    @Override
    public TaskSchedule schedule() {
        return TaskSchedule.every(Duration.ofSeconds(5));
    }

    @Override
    public void run() {
        links.checkMods();
    }
}
