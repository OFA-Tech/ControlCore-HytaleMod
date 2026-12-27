package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubHomeApi;
import net.ofatech.controlcore.api.HubPagesApi;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.moderation.PlayerReport;
import net.ofatech.controlcore.domain.model.moderation.ReportStatus;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The staff Reports page, the Home "Waiting for you" reports card and who may see them. */
class ModerationReportsScreenTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo staff;
    private PlayerInfo guest;
    private PlayerInfo victim;
    private HubPagesApi pages;
    private HubHomeApi home;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        staff = joinNonAdmin("Staff");
        guest = joinNonAdmin("Guest");
        victim = joinNonAdmin("Victim");
        // Staff holds the reports right (only admin/settings denied), guest does not.
        platform.deniedNodesFor.put(staff.id(), java.util.List.of("admin", "settings"));
        platform.deniedNodesFor.put(guest.id(), java.util.List.of("admin", "settings", "players.reports"));
        pages = ControlCoreApi.get().hub().pages();
        home = ControlCoreApi.get().hub().home();
    }

    private PlayerInfo joinNonAdmin(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(player.id(), java.util.List.of("admin", "settings"));
        return player;
    }

    private Result<PlayerReport> fileReport(PlayerInfo reporter, PlayerInfo about, String reason, String text) {
        var result = ControlCoreApi.get()
                .moderation()
                .actingFor(reporter.id())
                .report(reporter.id(), about.id(), reason, text);
        return result;
    }

    private CardGrid inbox(PlayerInfo player) {
        return pages.content(player.id(), "controlcore:reports").value().stream()
                .filter(CardGrid.class::isInstance)
                .map(CardGrid.class::cast)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void staffWithTheReportsRightSeeTheReportsPageAndEveryoneElseDoesNot() {
        assertThat(pages.visibleTo(staff.id())).extracting(p -> p.id()).contains("controlcore:reports");
        assertThat(pages.visibleTo(guest.id())).extracting(p -> p.id()).doesNotContain("controlcore:reports");
        assertThat(pages.content(guest.id(), "controlcore:reports").error().code())
                .isEqualTo("Hub.UnknownPage");
    }

    @Test
    void theReportsPageListsFiledReportsOpenFirst() {
        var first = fileReport(staff, victim, "spam", "repeated ads");
        var second = fileReport(admin, victim, "abuse", "");

        CardGrid grid = inbox(staff);
        assertThat(grid.cards()).hasSize(2);
        assertThat(grid.cards())
                .extracting(Card::id)
                .containsExactly(first.value().id(), second.value().id());
        assertThat(grid.cards()).extracting(c -> c.title().fallbackText()).allMatch(t -> t.startsWith("Report "));
    }

    @Test
    void reportDetailsShowReasonReportedAndCopiedPublicLines() {
        platform.chat.say(victim.id(), "Victim", "public line one");
        platform.clock.now = platform.clock.now.plusSeconds(1);
        platform.chat.say(victim.id(), "Victim", "public line two");

        fileReport(staff, victim, "cheating", "aimbot");

        CardGrid grid = inbox(staff);
        Card card = grid.cards().getFirst();
        String id = card.id();
        assertThat(card.title().key()).contains("controlcore.moderation.report_title");
        assertThat(card.body().fallbackText()).contains("Victim", "Cheating");
        List<HubElement> details = grid.details().get(id);
        assertThat(details)
                .extracting(HubElement::id)
                .contains("report:reporter:" + id, "report:reported:" + id, "report:reason:" + id);
        assertThat(details)
                .filteredOn(e -> e.id().startsWith("report:line:"))
                .extracting(e -> ((HubElement.Paragraph) e).text().fallbackText())
                .contains("Victim: public line one", "Victim: public line two");
    }

    @Test
    void staffDoNotSeeReportsAboutThemselvesInTheInboxCommandOrHomeCount() {
        var hidden = fileReport(admin, staff, "abuse", "hidden text").value();
        assertThat(home.visibleTo(staff.id())).extracting(HomeCard::id).doesNotContain("controlcore:reports-waiting");
        var visible = fileReport(admin, victim, "spam", "").value();

        assertThat(inbox(staff).cards()).extracting(Card::id).containsExactly(visible.id());
        assertThat(ControlCoreApi.get()
                        .moderation()
                        .actingFor(staff.id())
                        .reports()
                        .value())
                .extracting(PlayerReport::id)
                .containsExactly(visible.id());
        assertThat(platform.commands
                        .run("cc-reports", staff, Map.of())
                        .value()
                        .text()
                        .orElseThrow())
                .contains("Victim")
                .doesNotContain("hidden text", hidden.id(), "Staff");
        assertThat(home.visibleTo(staff.id()))
                .filteredOn(card -> card.id().equals("controlcore:reports-waiting"))
                .singleElement()
                .satisfies(
                        card -> assertThat(card.card().apply(staff.id()).body().fallbackText())
                                .isEqualTo("1 open reports"));
    }

    @Test
    void reportCardsAndCommandOutputUseTheStaffMembersLanguage() {
        String id = fileReport(guest, victim, "griefing", "").value().id();
        var cases = List.of(
                List.of("en-US", "Report ", "Griefing", "Guest reported Victim"),
                List.of("pt-BR", "Denúncia ", "Destruição", "Guest denunciou Victim"),
                List.of("es-ES", "Denuncia ", "Destrucción", "Guest denunció a Victim"));
        for (List<String> language : cases) {
            platform.players.languages.put(staff.id(), language.getFirst());
            var tr = service(Texts.class).forPlayer(Optional.of(staff.id()));
            Card card = inbox(staff).cards().getFirst();
            assertThat(tr.translate(card.title())).isEqualTo(language.get(1) + id);
            assertThat(tr.translate(card.body())).contains("Victim", language.get(2));
            assertThat(platform.commands
                            .run("cc-reports", staff, Map.of())
                            .value()
                            .text()
                            .orElseThrow())
                    .contains(language.get(3), language.get(2));
        }
    }

    @Test
    void aNonAdminStaffMembersCloseClickRecordsTheirIdentity() {
        String id = fileReport(guest, victim, "spam", "").value().id();
        HubView hub = open(staff, "controlcore:reports");
        press(hub, id);
        press(hub, "report:close:" + id);
        assertThat(platform.moderation.data.reports().getFirst().closedBy()).contains(staff.id());
    }

    @Test
    void losingTheReportsRightWhileThePageIsOpenRefusesTheCloseClick() {
        String id = fileReport(guest, victim, "spam", "").value().id();
        var page = pages.visibleTo(staff.id()).stream()
                .filter(candidate -> candidate.id().equals("controlcore:reports"))
                .findFirst()
                .orElseThrow();
        HubView hub = open(staff, "controlcore:reports");
        press(hub, id);
        platform.deniedNodesFor.put(staff.id(), List.of("admin", "settings", "players.reports"));
        press(hub, "report:close:" + id);
        page.onClick().apply(HubClick.of(staff.id(), page.id(), "report:close:" + id));
        assertThat(platform.moderation.data.reports().getFirst().status()).isEqualTo(ReportStatus.OPEN);
    }

    @Test
    void aPreviouslyVisibleInboxDoesNotTryToRenderAPlayersPrivateReceipts() {
        fileReport(staff, victim, "spam", "").value();
        var page = pages.visibleTo(staff.id()).stream()
                .filter(candidate -> candidate.id().equals("controlcore:reports"))
                .findFirst()
                .orElseThrow();

        platform.deniedNodesFor.put(staff.id(), List.of("admin", "settings", "players.reports"));

        assertThat(page.content().apply(staff.id())).noneMatch(CardGrid.class::isInstance);
    }

    @Test
    void openThePlayerGoesToPlayersAndNamesTheReportedPlayer() {
        String id = fileReport(guest, victim, "spam", "").value().id();
        HubView hub = open(staff, "controlcore:reports");
        press(hub, id);

        var opened = click(hub, "report:open:" + id, Optional.empty());

        assertThat(opened.builtIn()).contains(ControlPanelTab.PLAYERS);
        assertThat(opened.notice()).contains(victim.name());
    }

    @Test
    void openThePlayerIsHiddenAndAStaleCallbackCannotOpenAHiddenPlayersTab() {
        String id = fileReport(guest, victim, "spam", "").value().id();
        var page = pages.visibleTo(staff.id()).stream()
                .filter(candidate -> candidate.id().equals("controlcore:reports"))
                .findFirst()
                .orElseThrow();
        String button = "report:open:" + id;
        assertThat(openButtonIds(inbox(staff), id)).contains(button);

        assertThat(platform.commands
                        .run("cc-set", admin, Map.of("id", "controlcore:control-panel-enabled", "value", "false"))
                        .isSuccess())
                .isTrue();

        assertThat(openButtonIds(inbox(staff), id)).doesNotContain(button);
        assertThat(page.onClick()
                        .apply(HubClick.of(staff.id(), page.id(), button))
                        .openPage())
                .isEmpty();
    }

    @Test
    void warnFromTheInboxSavesTheTypedReasonAndTheClickingStaffMember() {
        String id = fileReport(guest, victim, "spam", "report evidence").value().id();
        HubView hub = open(staff, "controlcore:reports");
        press(hub, id);

        var result = click(hub, "report:warn:" + id, Optional.of("Stop flooding chat"));

        assertThat(result.notice()).contains("Warning 1 saved for Victim");
        assertThat(platform.moderation.data.warnings()).singleElement().satisfies(warning -> {
            assertThat(warning.player()).isEqualTo(victim.id());
            assertThat(warning.staff()).contains(staff.id());
            assertThat(warning.reason()).isEqualTo("Stop flooding chat");
        });
    }

    @Test
    void blankWarnUsesTheReportReasonInsteadOfTheReportText() {
        String id =
                fileReport(guest, victim, "cheating", "report evidence").value().id();
        HubView hub = open(staff, "controlcore:reports");
        press(hub, id);
        click(hub, "report:warn:" + id, Optional.of(""));

        assertThat(platform.moderation.data.warnings())
                .singleElement()
                .satisfies(warning -> assertThat(warning.reason()).isEqualTo("Cheating"));
    }

    @Test
    void aStaleWarnCallbackRefusesWhenTheStaffMemberLosesWarn() {
        String id = fileReport(guest, victim, "spam", "").value().id();
        var page = pages.visibleTo(staff.id()).stream()
                .filter(candidate -> candidate.id().equals("controlcore:reports"))
                .findFirst()
                .orElseThrow();
        String field = "report:warn:" + id;
        assertThat(inbox(staff).details().get(id)).extracting(HubElement::id).contains(field);
        platform.deniedNodesFor.put(staff.id(), List.of("admin", "settings", "players.warn"));

        assertThat(inbox(staff).details().get(id)).extracting(HubElement::id).doesNotContain(field);
        var reply =
                page.onClick().apply(HubClick.of(staff.id(), page.id(), field).withValue("warn"));

        assertThat(reply.notice().fallbackText()).isNotBlank();
        assertThat(platform.moderation.data.warnings()).isEmpty();
    }

    @Test
    void warnRefusesIfTheReportedPlayerHasBecomeAnAdmin() {
        String id = fileReport(guest, victim, "spam", "").value().id();
        HubView hub = open(staff, "controlcore:reports");
        press(hub, id);
        platform.deniedNodesFor.remove(victim.id());

        var result = click(hub, "report:warn:" + id, Optional.of("warn"));

        assertThat(result.notice()).contains("admin");
        assertThat(platform.moderation.data.warnings()).isEmpty();
    }

    @Test
    void warnCannotActOnAReportAboutTheClickingStaffMember() {
        String id = fileReport(guest, staff, "spam", "").value().id();
        var page = pages.visibleTo(staff.id()).stream()
                .filter(candidate -> candidate.id().equals("controlcore:reports"))
                .findFirst()
                .orElseThrow();

        var reply = page.onClick()
                .apply(HubClick.of(staff.id(), page.id(), "report:warn:" + id).withValue("warn"));
        var missing = page.onClick()
                .apply(HubClick.of(staff.id(), page.id(), "report:warn:missing").withValue("warn"));

        assertThat(reply.notice()).isEqualTo(missing.notice());
        assertThat(platform.moderation.data.warnings()).isEmpty();
    }

    private static List<String> openButtonIds(CardGrid grid, String id) {
        return grid.details().get(id).stream()
                .filter(HubElement.Buttons.class::isInstance)
                .map(HubElement.Buttons.class::cast)
                .flatMap(row -> row.buttons().stream())
                .map(button -> button.id())
                .toList();
    }

    @Test
    void theReportedStaffMemberCannotCloseTheirOwnReportFromTheInbox() {
        String id = fileReport(guest, staff, "spam", "").value().id();
        HubView hub = open(staff, "controlcore:reports");
        press(hub, id);
        press(hub, "report:close:" + id);
        assertThat(platform.moderation.data.reports().getFirst().status()).isEqualTo(ReportStatus.OPEN);
    }

    private HubView open(PlayerInfo who, String page) {
        assertThat(platform.commands.run("cc-hub", who, Map.of("page", page)).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    private static void press(HubView hub, String id) {
        click(hub, id, Optional.empty());
    }

    private static HubView.View click(HubView hub, String id, Optional<String> value) {
        var view = hub.current();
        return hub.click(view.pageId(), view.cardId(), id, value).orElseThrow();
    }

    @Test
    void theHomeReportsCardAppearsForStaffWhenThereAreOpenReports() {
        assertThat(home.visibleTo(staff.id())).extracting(HomeCard::id).doesNotContain("controlcore:reports-waiting");

        fileReport(staff, victim, "spam", "");

        assertThat(home.visibleTo(staff.id())).extracting(HomeCard::id).contains("controlcore:reports-waiting");
        assertThat(home.visibleTo(guest.id())).extracting(HomeCard::id).doesNotContain("controlcore:reports-waiting");
    }

    @Test
    void closingAReportClosesItButKeepsItInTheInbox() {
        var filed = ControlCoreApi.get().moderation().actingFor(staff.id()).report(staff.id(), victim.id(), "spam", "");
        String id = filed.value().id();

        assertThat(inbox(staff).cards()).extracting(Card::id).contains(id);

        assertThat(ControlCoreApi.get()
                        .moderation()
                        .actingFor(admin.id())
                        .close(id, false)
                        .isSuccess())
                .isTrue();

        // Closed reports are still listed until retention deletes them after 90 days.
        assertThat(inbox(staff).cards()).extracting(Card::id).contains(id);
        assertThat(ControlCoreApi.get()
                        .moderation()
                        .actingFor(admin.id())
                        .reports()
                        .value())
                .filteredOn(report -> report.id().equals(id))
                .extracting(PlayerReport::status)
                .containsExactly(ReportStatus.CLOSED);
    }

    @Test
    void eachReportStatusIsLocalizedOnTheCardInDetailsAndInChat() {
        String open = fileReport(guest, victim, "spam", "").value().id();
        String closed = fileReport(staff, victim, "abuse", "").value().id();
        PlayerInfo another = joinNonAdmin("Another");
        String notNeeded = fileReport(guest, another, "griefing", "").value().id();
        var moderation = ControlCoreApi.get().moderation().actingFor(admin.id());
        assertThat(moderation.close(closed, false).isSuccess()).isTrue();
        assertThat(moderation.close(notNeeded, true).isSuccess()).isTrue();

        var languages = Map.of(
                "en-US", List.of("Open", "Closed", "Closed as not needed"),
                "pt-BR", List.of("Aberta", "Encerrada", "Encerrada como desnecessária"),
                "es-ES", List.of("Abierta", "Cerrada", "Cerrada por innecesaria"));
        var ids = List.of(open, closed, notNeeded);
        for (var language : languages.entrySet()) {
            platform.players.languages.put(staff.id(), language.getKey());
            var tr = service(Texts.class).forPlayer(Optional.of(staff.id()));
            CardGrid grid = inbox(staff);
            String command = platform.commands
                    .run("cc-reports", staff, Map.of())
                    .value()
                    .text()
                    .orElseThrow();
            for (int i = 0; i < ids.size(); i++) {
                String id = ids.get(i);
                String status = language.getValue().get(i);
                Card card = grid.cards().stream()
                        .filter(row -> row.id().equals(id))
                        .findFirst()
                        .orElseThrow();
                assertThat(tr.translate(card.state())).isEqualTo(status);
                assertThat(grid.details().get(id))
                        .filteredOn(row -> row.id().equals("report:status:" + id))
                        .singleElement()
                        .satisfies(row -> assertThat(tr.translate(((HubElement.Fact) row).value()))
                                .isEqualTo(status));
                assertThat(command).contains("[" + status + "]");
            }
        }
    }

    @Test
    void closingAReportHidesBothActionsAndRefusesAStalePress() {
        String id = fileReport(guest, victim, "spam", "").value().id();
        String close = "report:close:" + id;
        String notNeeded = "report:close-not-needed:" + id;
        var page = pages.visibleTo(staff.id()).stream()
                .filter(candidate -> candidate.id().equals("controlcore:reports"))
                .findFirst()
                .orElseThrow();
        assertThat(openButtonIds(inbox(staff), id)).contains(close, notNeeded);
        var moderation = ControlCoreApi.get().moderation().actingFor(admin.id());
        assertThat(moderation.close(id, false).isSuccess()).isTrue();

        var stale = page.onClick().apply(HubClick.of(staff.id(), page.id(), notNeeded));

        assertThat(stale.notice().fallbackText()).isEqualTo("That report is already closed.");
        assertThat(platform.moderation.data.reports().getFirst().closedBy()).contains(admin.id());
        assertThat(moderation.close(id, true).error().code()).isEqualTo("Moderation.ReportAlreadyClosed");
        assertThat(openButtonIds(inbox(staff), id)).doesNotContain(close, notNeeded);
    }
}
