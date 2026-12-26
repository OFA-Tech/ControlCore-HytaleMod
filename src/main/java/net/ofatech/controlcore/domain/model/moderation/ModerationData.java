package net.ofatech.controlcore.domain.model.moderation;

import java.time.Instant;
import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Everything the moderation save file holds. */
public record ModerationData(
        List<StaffNote> notes, List<PlayerWarning> warnings, List<StepUse> steps, List<PlayerReport> reports) {

    public static final ModerationData EMPTY = new ModerationData(List.of());

    public ModerationData(List<StaffNote> notes) {
        this(notes, List.of(), List.of(), List.of());
    }

    public ModerationData {
        notes = List.copyOf(notes);
        warnings = List.copyOf(warnings);
        steps = List.copyOf(steps);
        reports = List.copyOf(reports);
    }

    /** A reserved count, even if its warning is deleted. Holds no staff identity or reason. */
    public record StepUse(PlayerId player, int count, Instant at) {}
}
