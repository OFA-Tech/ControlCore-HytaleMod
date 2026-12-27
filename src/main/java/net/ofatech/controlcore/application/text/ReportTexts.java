package net.ofatech.controlcore.application.text;

import net.ofatech.controlcore.domain.model.moderation.ReportStatus;
import net.ofatech.controlcore.domain.model.text.Text;

/** Labels for report reasons and statuses. */
public final class ReportTexts {

    private ReportTexts() {}

    public static Text reason(String id) {
        return switch (id) {
            case "spam" -> Text.key("controlcore.moderation.reason_spam", "Spam");
            case "abuse" -> Text.key("controlcore.moderation.reason_abuse", "Abuse");
            case "cheating" -> Text.key("controlcore.moderation.reason_cheating", "Cheating");
            case "griefing" -> Text.key("controlcore.moderation.reason_griefing", "Griefing");
            default -> Text.key("controlcore.moderation.reason_other", "Other");
        };
    }

    public static Text status(ReportStatus status) {
        return switch (status) {
            case OPEN -> Text.key("controlcore.moderation.report_status_open", "Open");
            case CLOSED -> Text.key("controlcore.moderation.report_status_closed", "Closed");
            case NOT_NEEDED -> Text.key("controlcore.moderation.report_status_not_needed", "Closed as not needed");
        };
    }
}
