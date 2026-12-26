package net.ofatech.controlcore.domain.model.moderation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A staff report or a reporter's receipt. A receipt has just the ID and open/closed status: its time and
 * player IDs are null, and the reason, text, closure details and chat lines are empty.
 */
public record PlayerReport(
        String id,
        Instant at,
        PlayerId reporter,
        PlayerId reported,
        String reason,
        String text,
        ReportStatus status,
        Optional<PlayerId> closedBy,
        Optional<Instant> closedAt,
        List<ReportLine> lines) {

    /** The reasons a report may be filed with; anything else is refused. */
    public static final List<String> REASONS = List.of("spam", "abuse", "cheating", "griefing", "other");

    public PlayerReport {
        lines = List.copyOf(lines);
    }

    /** A public chat line of the reported player, copied into the report when it is filed. */
    public record ReportLine(PlayerId player, String name, String text, Instant at) {}
}
