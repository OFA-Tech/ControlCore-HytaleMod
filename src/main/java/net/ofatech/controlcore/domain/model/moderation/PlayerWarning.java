package net.ofatech.controlcore.domain.model.moderation;

import java.time.Instant;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

public record PlayerWarning(
        String id,
        Instant at,
        PlayerId player,
        Optional<PlayerId> staff,
        String reason,
        String step,
        StepStatus status) {

    public enum StepStatus {
        NONE,
        PENDING,
        RAN,
        FAILED,
        KEPT
    }

    public PlayerWarning withStatus(StepStatus next) {
        return new PlayerWarning(id, at, player, staff, reason, step, next);
    }
}
