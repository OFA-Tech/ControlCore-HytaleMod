package net.ofatech.controlcore.domain.ports.game;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

public interface PlayerTuning {

    /**
     * What to write for one player.
     *
     * @param speedRatio the ratio of the game's own default speed (1.0 unchanged, 0 frozen)
     * @param jumpRatio the ratio of the game's own default jump
     * @param movement whether speed and jump are written at all; false leaves whatever the game or another mod set
     */
    record Tuning(double speedRatio, double jumpRatio, int sectionsPerSecond, int sectionsPerTick, boolean movement) {

        public static final Tuning NONE = new Tuning(1.0, 1.0, 0, 0, false);

        public int speedPercent() {
            return (int) Math.round(speedRatio * 100);
        }

        public int jumpPercent() {
            return (int) Math.round(jumpRatio * 100);
        }
    }

    PlayerTuning NONE = new PlayerTuning() {
        @Override
        public Optional<String> worldOf(PlayerId player) {
            return Optional.empty();
        }

        @Override
        public void apply(PlayerId player, Tuning tuning) {}
    };

    Optional<String> worldOf(PlayerId player);

    void apply(PlayerId player, Tuning tuning);
}
