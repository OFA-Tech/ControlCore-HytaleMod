package net.ofatech.controlcore.application.health;

/** What ControlCore itself was doing at a moment in time, for attributing a lag spike. */
public interface SpikeActivity {

    boolean backupRunning();

    boolean restartCountdown();

    boolean slowdownActive();

    /** Nothing is going on: every spike row shows {@code during: } (empty). */
    static SpikeActivity none() {
        return new SpikeActivity() {
            @Override
            public boolean backupRunning() {
                return false;
            }

            @Override
            public boolean restartCountdown() {
                return false;
            }

            @Override
            public boolean slowdownActive() {
                return false;
            }

            @Override
            public String toString() {
                return "none";
            }
        };
    }
}
