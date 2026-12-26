package net.ofatech.controlcore.application.text;

import net.ofatech.controlcore.domain.model.text.Text;

/** Labels for the fixed report reason IDs. */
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
}
