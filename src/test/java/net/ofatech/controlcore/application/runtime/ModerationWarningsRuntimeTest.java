package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.ModerationApi;
import net.ofatech.controlcore.api.NotificationsApi;
import net.ofatech.controlcore.application.automation.SessionService;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.players.ModerationService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.application.players.PlayerModeration;
import net.ofatech.controlcore.application.players.PlayerRights;
import net.ofatech.controlcore.application.players.WarningSteps;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.PlayerWarned;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.ports.config.SettingStore;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.system.Log;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModerationWarningsRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo target;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        target = platform.players.join("Target");
    }

    @Test
    void commandSavesAWarningAndHistoryDoesNotCarryItsReason() {
        assertThat(strike("Target", "a private reason")).contains("Warning");
        assertThat(platform.changeLog.records)
                .filteredOn(entry -> entry.target().startsWith("player:warning:"))
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.oldValue()).doesNotContain("a private reason");
                    assertThat(entry.newValue()).doesNotContain("a private reason");
                });
    }

    @Test
    void warningReasonMustHaveOneToTwoHundredCharacters() {
        assertThat(strike("Target", "")).isEqualTo("Moderation.BadReason");
        assertThat(strike("Target", "   ")).isEqualTo("Moderation.BadReason");
        assertThat(strike("Target", "x".repeat(201))).isEqualTo("Moderation.BadReason");
        assertThat(strike("Target", "x".repeat(200))).contains("Warning");
    }

    @Test
    void failedWriteLeavesNoHistoryEntryAndIsReported() {
        platform.moderation.writable = false;
        int before = platform.changeLog.records.size();
        assertThat(strike("Target", "reason")).isEqualTo("Moderation.NotSaved");
        assertThat(platform.changeLog.records).hasSize(before);
    }

    @Test
    void commandRefusesAnUnknownPlayerAndSelf() {
        assertThat(strike("DoesNotExist", "reason")).isEqualTo("Players.Unknown");
        assertThat(strike(admin.name(), "reason")).isEqualTo("Players.Self");
    }

    @Test
    void adminProtectionAndWarnPermissionAreChecked() {
        platform.deniedNodesFor.put(target.id(), List.of("admin", "settings"));
        assertThat(strike(target, admin.name(), "reason")).isEqualTo("Players.ProtectedAdmin");
        platform.deniedNodesFor.put(target.id(), List.of("admin", "settings", "players.warn"));
        assertThat(strike(target, admin.name(), "reason")).isEqualTo("Moderation.Forbidden");
    }

    @Test
    void thirdWarningMutesAndConcurrentWarningsTriggerTheFifthCountOnlyOnce() {
        for (int i = 0; i < 3; i++) {
            assertThat(strike("Target", "reason")).contains("Warning");
        }
        assertThat(platform.changeLog.records)
                .anySatisfy(entry -> assertThat(entry.target()).startsWith("player:mute:"));
        PlayerInfo secondStaff = platform.players.join("Second");
        CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> strike("Target", "fourth or fifth"));
        CompletableFuture<String> second =
                CompletableFuture.supplyAsync(() -> strike(secondStaff, "Target", "fourth or fifth"));
        assertThat(first.join()).contains("Warning");
        assertThat(second.join()).contains("Warning");
        assertThat(platform.admin.kicked).hasSize(1);
    }

    @Test
    void aStepNeverShortensAPermanentOrLongerMute() {
        steps("1 mute 10m");
        for (String length : List.of("permanent", "7d")) {
            warnings().forget(target.id());
            platform.commands.run("cc-mute", admin, Map.of("player", "Target", "length", length));
            String before = mutedUntil();
            int lines = muteLines();

            assertThat(strike("Target", "reason")).contains("already muted for longer");

            assertThat(mutedUntil()).isEqualTo(before);
            assertThat(muteLines()).isEqualTo(lines);
            assertThat(warnings().warnings(target.id()).value())
                    .singleElement()
                    .satisfies(found -> assertThat(found.stepStatus()).isEqualTo(ModerationApi.StepStatus.KEPT));
        }
    }

    @Test
    void aStepExtendsAShorterOrExpiredMute() {
        steps("1 mute 10m");
        for (Duration wait : List.of(Duration.ZERO, Duration.ofMinutes(6))) {
            warnings().forget(target.id());
            platform.commands.run("cc-mute", admin, Map.of("player", "Target", "length", "5m"));
            platform.clock.now = platform.clock.now.plus(wait);

            assertThat(strike("Target", "reason")).contains("Step ran");

            assertThat(mutedUntil())
                    .isEqualTo(platform.clock.now.plus(Duration.ofMinutes(10)).toString());
        }
    }

    private String mutedUntil() {
        return platform.playerData.get(target.id(), "players.muted-until").orElse("");
    }

    private int muteLines() {
        return (int) platform.changeLog.records.stream()
                .filter(entry -> entry.target().startsWith("player:mute:"))
                .count();
    }

    @Test
    void aWarningExactlyThirtyDaysOldDoesNotCount() {
        assertThat(strike("Target", "old")).contains("Warning");
        platform.clock.now = platform.clock.now.plus(Duration.ofDays(30));
        assertThat(strike("Target", "new")).contains("Warning 1");
        assertThat(platform.changeLog.records)
                .noneSatisfy(entry -> assertThat(entry.target()).startsWith("player:mute:"));
    }

    @Test
    void anOfflineWarningIsSavedEvenWhenItsKickIsRefused() {
        steps("1 kick");
        platform.playerData.put(target.id(), SessionService.NAME, target.name());
        platform.players.leave(target);
        assertThat(strike("Target", "reason")).contains("step did not run");
        assertThat(warnings().warnings(target.id()).value())
                .singleElement()
                .satisfies(warning -> assertThat(warning.stepStatus()).isEqualTo(ModerationApi.StepStatus.FAILED));
        assertThat(platform.admin.kicked).isEmpty();
    }

    @Test
    void aThrowingStepLeavesTheWarningSavedAndReportsFailure() {
        steps("1 mute 10m");
        platform.playerData.putThrows = new IllegalStateException("private storage problem");
        assertThat(strike("Target", "my reason")).contains("step did not run");
        assertThat(warnings().warnings(target.id()).value())
                .singleElement()
                .satisfies(warning -> assertThat(warning.reason()).isEqualTo("my reason"));
    }

    @Test
    void aDeletedWarningLowersTheCountButNeverRepeatsTheSameStep() {
        steps("2 kick");
        ModerationApi api = warnings();
        assertThat(api.warn(target.id(), "first").value().count()).isEqualTo(1);
        var second = api.warn(target.id(), "second").value();
        assertThat(second.count()).isEqualTo(2);
        assertThat(second.warning().stepStatus()).isEqualTo(ModerationApi.StepStatus.RAN);
        assertThat(api.deleteWarning(target.id(), second.warning().id()).value())
                .isTrue();
        assertThat(api.warn(target.id(), "third").value().count()).isEqualTo(2);
        assertThat(platform.admin.kicked).hasSize(1);
        assertThat(platform.changeLog.records)
                .filteredOn(record -> record.target().startsWith("player:warning-deleted:"))
                .singleElement()
                .satisfies(record -> assertThat(record.newValue()).isEqualTo("erased"));
    }

    @Test
    void defaultSeventhWarningBansForOneDayAndUndoDoesNotDeleteTheWarning() {
        for (int i = 0; i < 7; i++) {
            assertThat(strike("Target", "private reason")).contains("Warning");
        }
        assertThat(platform.bans.bans.get(target.id()).expires()).contains(platform.clock.now.plus(Duration.ofDays(1)));
        assertThat(platform.bans.bans.get(target.id()).reason()).isEmpty();
        var ban = platform.changeLog.records.stream()
                .filter(record -> record.kind() == net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind.BAN)
                .findFirst()
                .orElseThrow();
        assertThat(platform.commands
                        .run("cc-rollback", admin, Map.of("change", Math.toIntExact(ban.id())))
                        .isSuccess())
                .isTrue();
        assertThat(platform.bans.bans).doesNotContainKey(target.id());
        assertThat(warnings().warnings(target.id()).value()).hasSize(7);
    }

    @Test
    void warningSurvivesJustBeforeButExpiresAtExactlyOneHundredEightyDays() {
        assertThat(strike("Target", "old")).contains("Warning");
        platform.clock.now = platform.clock.now.plus(Duration.ofDays(180)).minusNanos(1);
        assertThat(warnings().warnings(target.id()).value()).hasSize(1);
        platform.clock.now = platform.clock.now.plusNanos(1);
        assertThat(warnings().warnings(target.id()).value()).isEmpty();
        assertThat(platform.moderation.data.warnings()).isEmpty();
    }

    @Test
    void warningExpiryClearsThePlayersEditedCopies() {
        assertThat(strike("Target", "old")).contains("Warning");
        platform.clock.now = platform.clock.now.plus(Duration.ofDays(180));
        assertThat(warnings().warnings(target.id()).value()).isEmpty();
        assertThat(platform.moderation.erasedCopiesOf).contains(target.id());
    }

    @Test
    void newServiceLoadsTheFirstTwoWarningsBeforeApplyingTheThird() {
        assertThat(strike("Target", "one")).contains("Warning 1");
        assertThat(strike("Target", "two")).contains("Warning 2");
        var restarted = new ModerationService(
                        platform.moderation,
                        service(PlayerRights.class),
                        service(PlayerDirectory.class),
                        platform.playerData,
                        service(ChangeHistory.class),
                        platform.clock,
                        new net.ofatech.controlcore.application.players.RecentChat(platform.chat, platform.clock),
                        service(WarningSteps.class),
                        service(PlayerModeration.class),
                        service(BansService.class),
                        service(EventPublisher.class),
                        service(Log.class),
                        service(Texts.class),
                        platform.players,
                        service(NotificationsApi.class))
                .actingFor(admin.id());
        var receipt = restarted.warn(target.id(), "three").value();
        assertThat(receipt.count()).isEqualTo(3);
        assertThat(receipt.warning().stepStatus()).isEqualTo(ModerationApi.StepStatus.RAN);
    }

    @Test
    void ownerCanReadButCannotSeeStaffIdentityOrDelete() {
        var events = new java.util.ArrayList<PlayerWarned>();
        ControlCoreApi.get().events().subscribe(PlayerWarned.class, events::add);
        var warning = warnings().warn(target.id(), "private reason").value().warning();
        platform.deniedNodesFor.put(target.id(), List.of("admin", "settings", "players.warn"));
        var own = ControlCoreApi.get().moderation().actingFor(target.id());
        assertThat(own.warnings(target.id()).value()).singleElement().satisfies(visible -> {
            assertThat(visible.reason()).isEqualTo("private reason");
            assertThat(visible.staff()).isEmpty();
        });
        assertThat(own.warnings(admin.id()).error().code()).isEqualTo("Moderation.Forbidden");
        assertThat(own.deleteWarning(target.id(), warning.id()).error().code()).isEqualTo("Moderation.Forbidden");
        assertThat(ControlCoreApi.get()
                        .moderation()
                        .warnings(target.id())
                        .error()
                        .code())
                .isEqualTo("Moderation.Forbidden");
        assertThat(events).containsExactly(new PlayerWarned(warning.id(), target.id(), 1, Optional.empty()));
    }

    @Test
    void forgetRefusesFailedWritesAndRemovesWarningsAndTheirStepRecordsOnSuccess() {
        steps("1 kick");
        assertThat(strike("Target", "reason")).contains("Step ran");
        platform.moderation.writable = false;
        assertThat(warnings().forget(target.id()).error().code()).isEqualTo("Moderation.NotSaved");
        assertThat(platform.moderation.data.warnings()).hasSize(1);
        platform.moderation.writable = true;
        assertThat(warnings().forget(target.id()).value()).isEqualTo(1);
        assertThat(platform.moderation.data.warnings()).isEmpty();
        assertThat(platform.moderation.data.steps()).isEmpty();
    }

    @Test
    void forgetReportsFailureUntilCopiesAreDeletedAndDoesNotRecordSuccessEarly() {
        assertThat(strike("Target", "reason")).contains("Warning");
        platform.moderation.copiesStuck = true;
        int before = platform.changeLog.records.size();
        var failed = warnings().forget(target.id());
        assertThat(failed.error().code()).isEqualTo("Moderation.NotSaved");
        assertThat(failed.error().message().fallbackText()).contains("copy");
        assertThat(platform.changeLog.records).hasSize(before);
        platform.moderation.copiesStuck = false;
        assertThat(warnings().forget(target.id()).isSuccess()).isTrue();
        assertThat(platform.moderation.erasedCopiesOf).contains(target.id());
        assertThat(platform.changeLog.records).hasSize(before + 1);
    }

    @Test
    void emptyMalformedZeroAndHugeStepsDoNotRunAnAction() {
        for (String value : List.of("", "1 kick, bogus", "0 mute 10m", "9999999999999 ban 1d", "1 ban 9999999999d")) {
            warnings().forget(target.id());
            steps(value);
            assertThat(warnings().warn(target.id(), "reason").value().warning().stepStatus())
                    .as("steps: %s", value)
                    .isEqualTo(ModerationApi.StepStatus.NONE);
        }
        assertThat(platform.admin.kicked).isEmpty();
    }

    @Test
    void tooLargeSavedSettingDoesNotFallBackToDefaultPunishments() {
        service(SettingStore.class).put(new SettingId("controlcore", "warning-steps"), "9".repeat(100) + " mute 1m");
        for (int i = 0; i < 3; i++) {
            assertThat(warnings().warn(target.id(), "reason").value().warning().stepStatus())
                    .isEqualTo(ModerationApi.StepStatus.NONE);
        }
    }

    @Test
    void staffCannotDeleteTheirOwnWarningOrAnAdmins() {
        PlayerInfo moderator = platform.players.join("Moderator");
        platform.deniedNodesFor.put(moderator.id(), List.of("admin", "settings"));
        String own = warnings().warn(moderator.id(), "reason").value().warning().id();

        var deleted =
                ControlCoreApi.get().moderation().actingFor(moderator.id()).deleteWarning(moderator.id(), own);

        assertThat(deleted.error().code()).isEqualTo("Players.Self");
        assertThat(warnings().warnings(moderator.id()).value()).hasSize(1);

        PlayerInfo second = platform.players.join("Second");
        String admins = warnings().warn(second.id(), "reason").value().warning().id();
        var other = ControlCoreApi.get().moderation().actingFor(moderator.id()).deleteWarning(second.id(), admins);
        assertThat(other.error().code()).isEqualTo("Players.ProtectedAdmin");
    }

    @Test
    void thePlayersDetailsScreenShowsTheirWarnings() {
        warnings().warn(target.id(), "seen on details");
        platform.commands.run("cc-hub", admin, Map.of());
        var details = platform.controlPanel
                .lastContent
                .players()
                .orElseThrow()
                .details(target.id().value().toString())
                .join()
                .value();
        assertThat(details.lines()).anySatisfy(line -> assertThat(line.text()).contains("seen on details"));
    }

    private ModerationApi warnings() {
        return ControlCoreApi.get().moderation().actingFor(admin.id());
    }

    private void steps(String text) {
        assertThat(service(SettingsRegistry.class)
                        .write(new SettingId("controlcore", "warning-steps"), Optional.empty(), text)
                        .isSuccess())
                .isTrue();
    }

    private String strike(String player, String reason) {
        return strike(admin, player, reason);
    }

    private String strike(PlayerInfo staff, String player, String reason) {
        assertThat(platform.commands.commands).containsKey("cc-strike");
        return platform.commands
                .run("cc-strike", staff, Map.of("player", player, "reason", reason))
                .fold(reply -> reply.text().orElse(""), error -> error.code());
    }
}
