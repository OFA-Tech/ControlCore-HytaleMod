package net.ofatech.controlcore.application.slowdown;

import com.google.auto.service.AutoService;
import java.time.Duration;
import net.ofatech.controlcore.application.component.ModTask;
import net.ofatech.controlcore.application.component.TaskSchedule;

@AutoService(ModTask.class)
public final class SlowdownTask implements ModTask {

    private final SlowdownService slowdown;

    public SlowdownTask(SlowdownService slowdown) {
        this.slowdown = slowdown;
    }

    @Override
    public TaskSchedule schedule() {
        return TaskSchedule.every(Duration.ofSeconds(10));
    }

    @Override
    public void run() {
        slowdown.tick();
    }
}
