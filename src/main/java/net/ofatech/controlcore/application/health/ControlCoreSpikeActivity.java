package net.ofatech.controlcore.application.health;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.backups.BackupService;
import net.ofatech.controlcore.application.restart.RestartService;
import net.ofatech.controlcore.application.slowdown.SlowdownService;

/** What ControlCore itself was doing when a lag spike was sampled. */
@AutoService(SpikeActivity.class)
public final class ControlCoreSpikeActivity implements SpikeActivity {

    private final BackupService backups;
    private final RestartService restart;
    private final SlowdownService slowdown;

    public ControlCoreSpikeActivity(BackupService backups, RestartService restart, SlowdownService slowdown) {
        this.backups = backups;
        this.restart = restart;
        this.slowdown = slowdown;
    }

    @Override
    public boolean backupRunning() {
        return backups.running();
    }

    @Override
    public boolean restartCountdown() {
        return restart.counting();
    }

    @Override
    public boolean slowdownActive() {
        return slowdown.status(Optional.empty())
                .fold(
                        status -> status.on()
                                && (status.normalViewDistance() > 0
                                        || !status.worldsWithoutSpawning().isEmpty()),
                        error -> false);
    }
}
