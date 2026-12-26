package net.ofatech.controlcore.domain.model.moderation;

/** The life of a report: open until a staff member closes it, or closed as not needed. */
public enum ReportStatus {
    OPEN,
    CLOSED,
    /** Closed because, after looking, staff found nothing that needed action. */
    NOT_NEEDED
}
