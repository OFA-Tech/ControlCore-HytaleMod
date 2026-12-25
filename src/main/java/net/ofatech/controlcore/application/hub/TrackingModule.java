package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.time.Duration;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.domain.ports.game.Scheduler;

@AutoService(FeatureModule.class)
public final class TrackingModule implements FeatureModule {

    private final TrackingService tracking;
    private final Scheduler scheduler;
    private Scheduler.ScheduledTask timer;

    public TrackingModule(TrackingService tracking, Scheduler scheduler) {
        this.tracking = tracking;
        this.scheduler = scheduler;
    }

    @Override
    public void start(ModuleContext context) {
        timer = scheduler.schedule(Duration.ofSeconds(1), Duration.ofSeconds(1), tracking::draw);
    }

    @Override
    public void shutdown() {
        if (timer != null) {
            timer.cancel();
        }
    }
}
