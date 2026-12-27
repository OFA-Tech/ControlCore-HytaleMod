package net.ofatech.controlcore.application.health;

import java.time.Duration;

/** The sampling period for lag-spike history. */
final class LagSpikeTask {
    static final Duration PERIOD = Duration.ofSeconds(20);

    private LagSpikeTask() {}
}
