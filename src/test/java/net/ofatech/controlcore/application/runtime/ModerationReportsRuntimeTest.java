package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.ModerationApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hud.Overlay;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;
import net.ofatech.controlcore.domain.model.moderation.PlayerReport;
import net.ofatech.controlcore.domain.model.moderation.ReportStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Reports (CC-150) and the staff inbox (CC-151): filing, limits, the inbox, closing, erasing and retention. */
class ModerationReportsRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo ana;
    private PlayerInfo mia;
    private PlayerInfo leo;
    private PlayerInfo npc1;
    private PlayerInfo npc2;
    private PlayerInfo npc3;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        ana = platform.players.join("Ana");
        mia = platform.players.join("Mia");
        leo = joinNonAdmin("Leo");
        npc1 = joinNonAdmin("Npc1");
        npc2 = joinNonAdmin("Npc2");
        npc3 = joinNonAdmin("Npc3");
        platform.deniedNodesFor.put(ana.id(), java.util.List.of("admin", "settings", "players.reports"));
        platform.deniedNodesFor.put(mia.id(), java.util.List.of("admin", "settings", "players.reports"));
    }

    private PlayerInfo joinNonAdmin(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(player.id(), java.util.List.of("admin", "settings"));
        return player;
    }

    private String run(PlayerInfo who, String command, Map<String, Object> arguments) {
        return platform.commands
                .run(command, who, arguments)
                .fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
    }

    private ModerationApi as(PlayerInfo who) {
        return ControlCoreApi.get().moderation().actingFor(who.id());
    }

    private PlayerId randomPlayer() {
        return PlayerId.of(UUID.randomUUID());
    }

    @Test
    void aPlayerFilesAReportAndHistoryCarriesNoneOfItsContent() {
        int before = platform.changeLog.records.size();
        platform.chat.say(ana.id(), "Ana", "keep this out of the report");

        String answer = run(ana, "cc-report", Map.of("player", mia.name(), "reason", "abuse being mean"));

        assertThat(answer).doesNotStartWith("refused");
        assertThat(platform.changeLog.records).hasSize(before);
        List<PlayerReport> stored = as(admin).reports().value();
        assertThat(stored).extracting(PlayerReport::text).containsExactly("being mean");
        assertThat(stored).extracting(PlayerReport::reason).containsExactly("abuse");
        assertThat(stored.getFirst().lines()).isEmpty();
    }

    @Test
    void publicChatLinesOfTheReportedPlayerAreCopiedUpToFive() {
        for (int i = 1; i <= 6; i++) {
            platform.chat.say(mia.id(), "Mia", "line " + i);
        }

        assertThat(run(ana, "cc-report", Map.of("player", mia.name(), "reason", "cheating")))
                .doesNotStartWith("refused");
        List<PlayerReport> stored = as(admin).reports().value();
        assertThat(stored).hasSize(1);
        assertThat(stored.getFirst().lines()).hasSize(5);
        assertThat(stored.getFirst().lines().getFirst().text()).isEqualTo("line 2");
        assertThat(stored.getFirst().lines().getLast().text()).isEqualTo("line 6");
    }

    @Test
    void aReportCannotBeFiledAboutYourself() {
        assertThat(run(ana, "cc-report", Map.of("player", ana.name(), "reason", "spam")))
                .isEqualTo("refused: Moderation.ReportSelf");
    }

    @Test
    void aReportCannotBeFiledAboutAnAdmin() {
        assertThat(run(ana, "cc-report", Map.of("player", admin.name(), "reason", "spam")))
                .isEqualTo("refused: Players.ProtectedAdmin");
        assertThat(run(
                        admin,
                        "cc-report",
                        Map.of("player", platform.players.join("OtherAdmin").name(), "reason", "spam")))
                .isEqualTo("refused: Players.ProtectedAdmin");
    }

    @Test
    void theReporterGetsOnlyTheirReportIdAndOpenOrClosedStatus() {
        platform.chat.say(mia.id(), mia.name(), "copied evidence");
        var receipt =
                as(ana).report(ana.id(), mia.id(), "abuse", "submitted text").value();
        assertThat(receipt.lines()).isEmpty();
        assertThat(as(admin).close(receipt.id(), true).isSuccess()).isTrue();

        assertThat(as(ana).reports().value()).singleElement().satisfies(report -> {
            assertThat(report.id()).isEqualTo(receipt.id());
            assertThat(report.status()).isEqualTo(ReportStatus.CLOSED);
            assertThat(report.closedBy()).isEmpty();
            assertThat(report.closedAt()).isEmpty();
            assertThat(report.lines()).isEmpty();
            assertThat(report.text()).isEmpty();
            assertThat(report.reason()).isEmpty();
            assertThat(report.at()).isNull();
            assertThat(report.reporter()).isNull();
            assertThat(report.reported()).isNull();
        });
    }

    @Test
    void theSamePlayerCannotBeReportedTwiceWhileTheFirstIsOpen() {
        assertThat(run(ana, "cc-report", Map.of("player", mia.name(), "reason", "spam")))
                .doesNotStartWith("refused");
        assertThat(run(ana, "cc-report", Map.of("player", mia.name(), "reason", "abuse")))
                .isEqualTo("refused: Moderation.ReportOpen");
        String first = as(ana).reports().value().getFirst().id();
        assertThat(as(admin).close(first, false).isSuccess()).isTrue();
        assertThat(run(ana, "cc-report", Map.of("player", mia.name(), "reason", "abuse")))
                .doesNotStartWith("refused");
    }

    @Test
    void threeReportsPerReporterPerHour() {
        ModerationApi asAna = as(ana);
        assertThat(asAna.report(ana.id(), mia.id(), "spam", "").isSuccess()).isTrue();
        assertThat(asAna.report(ana.id(), leo.id(), "abuse", "").isSuccess()).isTrue();
        assertThat(asAna.report(ana.id(), npc1.id(), "cheating", "").isSuccess())
                .isTrue();
        assertThat(asAna.report(ana.id(), npc2.id(), "griefing", "").error().code())
                .isEqualTo("Moderation.ReportRateLimited");
        platform.clock.now = platform.clock.now.plus(Duration.ofHours(1));
        assertThat(asAna.report(ana.id(), npc3.id(), "other", "").isSuccess()).isTrue();
    }

    @Test
    void theReasonMustBeFromTheFixedListAndTheTextAtMostTwoHundredCharacters() {
        assertThat(run(ana, "cc-report", Map.of("player", mia.name(), "reason", "notareason")))
                .isEqualTo("refused: Moderation.BadReportReason");
        assertThat(run(ana, "cc-report", Map.of("player", mia.name(), "reason", "spam")))
                .doesNotStartWith("refused");
        assertThat(run(ana, "cc-report", Map.of("player", leo.name(), "reason", "spam " + "x".repeat(200))))
                .doesNotStartWith("refused");
        assertThat(run(ana, "cc-report", Map.of("player", npc1.name(), "reason", "spam " + "x".repeat(201))))
                .isEqualTo("refused: Moderation.BadReportText");
        assertThat(run(ana, "cc-report", Map.of("player", npc2.name(), "reason", "spam \u0007")))
                .isEqualTo("refused: Moderation.BadReportText");
    }

    @Test
    void theReportsInboxHoldsTwoHundredOpenReports() {
        fillReportsInbox();
        assertThat(as(admin).reports().value()).hasSize(200);
        platform.connectedPublisher.publish(new PlayerJoined(leo));
        platform.connectedPublisher.publish(new PlayerJoined(admin));
        assertThat(as(ana).report(ana.id(), leo.id(), "spam", "").error().code())
                .isEqualTo("Moderation.InboxFull");
        assertThat(platform.overlay.shown.get(admin.id()).toasts())
                .extracting(Overlay.Line::text)
                .anyMatch(text -> text.contains("200 reports"));
        assertThat(platform.overlay.shown.get(leo.id()).toasts()).isEmpty();
    }

    @Test
    void theFullInboxAlertHasOneServerWideTenMinuteCooldown() {
        fillReportsInbox();
        listenForInboxToast(admin);
        assertInboxFull(ana, leo);
        assertThat(platform.overlay.hytaleToasts).hasSize(1);

        assertInboxFull(mia, npc1);
        platform.clock.now = platform.clock.now.plusSeconds(599);
        assertInboxFull(ana, leo);
        assertThat(platform.overlay.hytaleToasts).hasSize(1);

        platform.clock.now = platform.clock.now.plusSeconds(1);
        assertInboxFull(mia, npc1);
        assertThat(platform.overlay.hytaleToasts).hasSize(2);
    }

    @Test
    void aRefusalWithOnlyTheReportedStaffMemberOnlineDoesNotConsumeTheCooldown() {
        fillReportsInbox();
        for (PlayerInfo other : List.of(admin, npc1, npc2, npc3)) {
            platform.deniedNodesFor.put(other.id(), List.of("admin", "settings", "players.reports"));
        }
        listenForInboxToast(leo);
        assertInboxFull(ana, leo);
        assertThat(platform.overlay.hytaleToasts).isEmpty();

        assertInboxFull(ana, mia);
        assertThat(platform.overlay.hytaleToasts).singleElement().asString().contains("200 reports");
    }

    @Test
    void staffCanReadTheInboxWhileAnInboxFullToastIsBeingSent() {
        fillReportsInbox();
        listenForInboxToast(admin);
        ModerationApi staff = as(admin);
        platform.overlay.onHytaleToast = () -> assertThat(
                        CompletableFuture.supplyAsync(() -> staff.reports().value())
                                .orTimeout(3, TimeUnit.SECONDS)
                                .join())
                .hasSize(200);

        assertInboxFull(ana, leo);
        assertThat(platform.overlay.hytaleToasts).hasSize(1);
    }

    private void listenForInboxToast(PlayerInfo staff) {
        platform.connectedPublisher.publish(new PlayerJoined(staff));
        assertThat(platform.commands
                        .run(
                                "cc-pref",
                                staff,
                                Map.of("id", "controlcore:toast-position", "value", "Hytale notifications"))
                        .isSuccess())
                .isTrue();
        platform.overlay.hytaleToasts.clear();
    }

    private void assertInboxFull(PlayerInfo reporter, PlayerInfo reported) {
        assertThat(as(reporter)
                        .report(reporter.id(), reported.id(), "spam", "")
                        .error()
                        .code())
                .isEqualTo("Moderation.InboxFull");
    }

    private void fillReportsInbox() {
        Instant now = platform.clock.now;
        List<PlayerReport> open = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            PlayerId target = nonAdminTarget();
            open.add(new PlayerReport(
                    "r-" + i,
                    now,
                    admin.id(),
                    target,
                    "spam",
                    "",
                    ReportStatus.OPEN,
                    Optional.empty(),
                    Optional.empty(),
                    List.of()));
        }
        platform.moderation.data = new ModerationData(List.of(), List.of(), List.of(), open);
    }

    @Test
    void staffSeeTheInboxOpenFirstAndAPlayerSeesOnlyTheirOwnReports() {
        assertThat(run(ana, "cc-report", Map.of("player", mia.name(), "reason", "spam")))
                .doesNotStartWith("refused");
        assertThat(run(mia, "cc-report", Map.of("player", ana.name(), "reason", "abuse")))
                .doesNotStartWith("refused");
        assertThat(run(mia, "cc-report", Map.of("player", leo.name(), "reason", "cheating")))
                .doesNotStartWith("refused");

        assertThat(as(ana).reports().value()).hasSize(1);
        assertThat(as(mia).reports().value()).hasSize(2);
        List<PlayerReport> inbox = as(admin).reports().value();
        assertThat(inbox).hasSize(3);
        assertThat(inbox).allMatch(report -> report.status() == ReportStatus.OPEN);
    }

    @Test
    void staffCannotCloseAReportAboutThemselvesOrAnAdminUnlessAdmin() {
        // A report about an admin, seeded directly in the store (such a report cannot be filed through the API).
        PlayerReport aboutAdmin = new PlayerReport(
                "r-admin",
                platform.clock.now,
                randomPlayer(),
                admin.id(),
                "spam",
                "",
                ReportStatus.OPEN,
                Optional.empty(),
                Optional.empty(),
                List.of());
        List<PlayerReport> seeded = new ArrayList<>(platform.moderation.data.reports());
        seeded.add(aboutAdmin);
        platform.moderation.data = new ModerationData(List.of(), List.of(), List.of(), seeded);

        String aboutAna = reportId(mia, ana.id(), "spam");
        assertThat(as(mia).close(aboutAna, false).error().code()).isEqualTo("Moderation.Forbidden");
        assertThat(as(admin).close(aboutAna, false).isSuccess()).isTrue();

        miaIsStaffWithReports();
        assertThat(as(mia).close("r-admin", false).error().code()).isEqualTo("Players.ProtectedAdmin");
        String aboutMia = reportId(admin, mia.id(), "abuse");
        assertThat(as(mia).close(aboutMia, false).error())
                .isEqualTo(as(mia).close("missing", false).error());
    }

    @Test
    void aFailedSaveSaysSoAndChangesNothing() {
        platform.moderation.writable = false;
        assertThat(run(ana, "cc-report", Map.of("player", mia.name(), "reason", "spam")))
                .isEqualTo("refused: Moderation.NotSaved");
        assertThat(platform.moderation.data.reports()).isEmpty();
    }

    @Test
    void forgetPlayerRemovesReportsNamingThePlayerAsReporterOrReported() {
        String byAna = reportId(ana, mia.id(), "spam");
        String aboutAna = reportId(mia, ana.id(), "abuse");
        String untouched = reportId(admin, leo.id(), "cheating");

        String answer =
                run(admin, "cc-forget", Map.of("player", ana.id().value().toString(), "confirm", "confirm"));

        assertThat(answer).doesNotStartWith("refused");
        assertThat(platform.moderation.data.reports())
                .extracting(PlayerReport::id)
                .containsExactly(untouched);
        assertThat(platform.moderation.erasedCopiesOf).contains(ana.id());
    }

    @Test
    void forgetPlayerFailsWithNotSavedWhenItCannotWrite() {
        platform.moderation.writable = false;
        assertThat(as(admin).forget(ana.id()).error().code()).isEqualTo("Moderation.NotSaved");
        assertThat(platform.moderation.data.reports()).isEmpty();
    }

    @Test
    void closedReportsAreDeletedAfterNinetyDaysAndOpenOnesAreKept() {
        PlayerReport closed =
                as(admin).report(admin.id(), npc1.id(), "spam", "").value();
        assertThat(as(admin).close(closed.id(), false).isSuccess()).isTrue();
        platform.clock.now = platform.clock.now.plus(Duration.ofDays(91));

        PlayerReport kept =
                as(admin).report(admin.id(), npc2.id(), "abuse", "keep me").value();

        List<PlayerReport> remaining = as(admin).reports().value();
        assertThat(remaining).noneMatch(report -> report.id().equals(closed.id()));
        assertThat(remaining).anyMatch(report -> report.id().equals(kept.id()));
    }

    private String reportId(PlayerInfo reporter, PlayerId reported, String reason) {
        return as(reporter).report(reporter.id(), reported, reason, "").value().id();
    }

    private PlayerId nonAdminTarget() {
        PlayerId target = PlayerId.of(UUID.randomUUID());
        platform.deniedNodesFor.put(target, java.util.List.of("admin", "settings"));
        return target;
    }

    private void miaIsStaffWithReports() {
        platform.deniedNodesFor.put(
                mia.id(),
                java.util.stream.Stream.concat(
                                java.util.stream.Stream.of("admin", "settings"),
                                java.util.stream.Stream.of(
                                        "players.kick",
                                        "players.gamemode",
                                        "players.teleport",
                                        "players.whitelist",
                                        "players.mute",
                                        "players.freeze",
                                        "players.inventory"))
                        .toList());
    }
}
