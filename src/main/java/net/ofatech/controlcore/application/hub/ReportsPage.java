package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.ofatech.controlcore.application.players.ModerationService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.application.text.ReportTexts;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubElement.Fact;
import net.ofatech.controlcore.domain.model.hub.HubElement.Heading;
import net.ofatech.controlcore.domain.model.hub.HubElement.Paragraph;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.moderation.PlayerReport;
import net.ofatech.controlcore.domain.model.moderation.ReportStatus;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Result;

/** The staff reports inbox: open reports first, with the reason, the reported player, the copied chat lines and
 * Close / Close as not needed buttons. Staff with the Reports right only; the right is checked again on press. */
final class ReportsPage {

    private static final String HEADING = "controlcore.moderation.reports";

    private final ModerationService moderation;
    private final PlayerDirectory directory;
    private final Translator tr;
    private final BooleanSupplier mayOpenPlayers;

    ReportsPage(
            ModerationService moderation, PlayerDirectory directory, Translator tr, BooleanSupplier mayOpenPlayers) {
        this.moderation = moderation;
        this.directory = directory;
        this.tr = tr;
        this.mayOpenPlayers = mayOpenPlayers;
    }

    List<HubElement> read() {
        Result<List<PlayerReport>> found = moderation.staffReports();
        List<HubElement> elements = new ArrayList<>();
        elements.add(Heading.of("reports:heading", Text.key(HEADING, "Reports")));
        if (found.isFailure()) {
            elements.add(Paragraph.of(
                    "reports:unreadable",
                    Text.key("controlcore.moderation.reports_unreadable", "The reports could not be read.")));
            return elements;
        }
        List<PlayerReport> reports = found.value();
        if (reports.isEmpty()) {
            elements.add(Paragraph.of(
                    "reports:empty", Text.key("controlcore.moderation.inbox_empty", "The reports inbox is empty.")));
            return elements;
        }
        List<Card> cards = new ArrayList<>();
        Map<String, List<HubElement>> details = new LinkedHashMap<>();
        boolean showOpen = mayOpenPlayers.getAsBoolean();
        boolean showWarn = moderation.mayWarn();
        for (PlayerReport report : reports) {
            String id = report.id();
            cards.add(reportCard(id, report));
            details.put(id, reportDetails(id, report, showOpen, showWarn));
        }
        elements.add(CardGrid.of("reports", cards).withDetails(details));
        return elements;
    }

    private Card reportCard(String id, PlayerReport report) {
        return Card.of(
                        id,
                        reportTitle(id),
                        Text.key("controlcore.moderation.report_summary", "{player} — {reason}")
                                .with(
                                        "player",
                                        directory.nameOf(report.reported()),
                                        "reason",
                                        tr.translate(ReportTexts.reason(report.reason()))))
                .withMark(
                        report.status() == ReportStatus.OPEN ? HubElement.Mark.LIVE : HubElement.Mark.DONE,
                        ReportTexts.status(report.status()));
    }

    private static Text reportTitle(String id) {
        return Text.key("controlcore.moderation.report_title", "Report {id}").with("id", id);
    }

    private List<HubElement> reportDetails(String id, PlayerReport report, boolean showOpen, boolean showWarn) {
        List<HubElement> about = new ArrayList<>();
        about.add(Heading.of("report:name:" + id, reportTitle(id)));
        about.add(new Fact(
                "report:status:" + id,
                Text.key("controlcore.moderation.report_status_field", "Status"),
                ReportTexts.status(report.status())));
        about.add(new Fact(
                "report:reporter:" + id,
                Text.key("controlcore.moderation.report_reporter", "Reporter"),
                Text.of(directory.nameOf(report.reporter()))));
        about.add(new Fact(
                "report:reported:" + id,
                Text.key("controlcore.moderation.report_reported", "Reported"),
                Text.of(directory.nameOf(report.reported()))));
        about.add(new Fact(
                "report:reason:" + id,
                Text.key("controlcore.moderation.report_reason_field", "Reason"),
                ReportTexts.reason(report.reason())));
        if (!report.text().isBlank()) {
            about.add(new Fact(
                    "report:text:" + id,
                    Text.key("controlcore.moderation.report_text_field", "Text"),
                    Text.of(report.text())));
        }
        for (PlayerReport.ReportLine line : report.lines()) {
            about.add(Paragraph.of(
                    "report:line:" + id + ":" + line.at().toString(),
                    Text.of(directory.nameOf(line.player()) + ": " + line.text())));
        }
        List<HubButton> buttons = new ArrayList<>();
        if (showOpen) {
            buttons.add(HubButton.of(
                    "report:open:" + id, Text.key("controlcore.moderation.report_open_player", "Open the player")));
        }
        if (report.status() == ReportStatus.OPEN) {
            buttons.add(HubButton.of("report:close:" + id, Text.key("controlcore.moderation.close", "Close")));
            buttons.add(HubButton.of(
                    "report:close-not-needed:" + id,
                    Text.key("controlcore.moderation.close_not_needed", "Close as not needed")));
        }
        if (!buttons.isEmpty()) {
            about.add(HubElement.Buttons.of("report:actions:" + id, buttons.toArray(new HubButton[0])));
        }
        if (showWarn) {
            about.add(new HubElement.Field(
                    "report:warn:" + id,
                    Text.key(
                            "controlcore.moderation.report_warn_hint", "Warning reason (blank uses the report reason)"),
                    "",
                    200,
                    Optional.of(Text.key("controlcore.moderation.report_warn", "Warn"))));
        }
        return about;
    }

    /** Resolve actions as the clicking staff member, with current permissions. */
    Function<HubClick, HubReply> onClick() {
        return click -> {
            String elementId = click.elementId();
            if (elementId.startsWith("report:open:")) {
                if (!mayOpenPlayers.getAsBoolean()) {
                    return gone();
                }
                return onReport(
                        elementId.substring("report:open:".length()),
                        report -> HubReply.of(Text.key(
                                                "controlcore.moderation.report_select_player",
                                                "Select {player} in Players.")
                                        .with("player", directory.nameOf(report.reported())))
                                .opening(HubMenu.id(ControlPanelTab.PLAYERS)));
            }
            if (elementId.startsWith("report:warn:")) {
                return onReport(elementId.substring("report:warn:".length()), report -> {
                    String typed = click.value().orElse("").strip();
                    String reason = typed.isEmpty() ? tr.translate(ReportTexts.reason(report.reason())) : typed;
                    return moderation
                            .warnShown(report.reported(), reason, tr)
                            .fold(
                                    notice -> HubReply.of(Text.of(notice)),
                                    error -> HubReply.refused(Text.of(tr.error(error))));
                });
            }
            if (elementId.startsWith("report:close:")) {
                String id = elementId.substring("report:close:".length());
                Result<Boolean> closed = moderation.close(id, false);
                return closed.fold(
                        done -> HubReply.of(Text.of(tr.t("controlcore.moderation.report_closed"))),
                        error -> HubReply.refused(Text.of(tr.error(error))));
            }
            if (elementId.startsWith("report:close-not-needed:")) {
                String id = elementId.substring("report:close-not-needed:".length());
                Result<Boolean> closed = moderation.close(id, true);
                return closed.fold(
                        done -> HubReply.of(Text.of(tr.t("controlcore.moderation.report_closed"))),
                        error -> HubReply.refused(Text.of(tr.error(error))));
            }
            return HubReply.none();
        };
    }

    private HubReply onReport(String id, Function<PlayerReport, HubReply> action) {
        return moderation
                .staffReports()
                .fold(
                        reports -> reports.stream()
                                .filter(report -> report.id().equals(id))
                                .findFirst()
                                .map(action)
                                .orElseGet(ReportsPage::gone),
                        error -> HubReply.refused(Text.of(tr.error(error))));
    }

    private static HubReply gone() {
        return HubReply.refused(Text.key("controlcore.hub.gone", "That is no longer available."));
    }
}
