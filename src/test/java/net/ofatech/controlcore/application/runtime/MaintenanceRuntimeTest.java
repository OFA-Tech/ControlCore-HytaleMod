package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.ServerApi;
import net.ofatech.controlcore.application.maintenance.MaintenanceService;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.server.MaintenanceState;
import net.ofatech.controlcore.domain.model.serverconfig.ConfigEntry;
import net.ofatech.controlcore.domain.model.serverconfig.ConfigValueKind;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MaintenanceRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo guest;
    private PlayerInfo vip;

    @BeforeEach
    void startUp() {
        platform.serverConfig.entries.add(new ConfigEntry(
                "MOTD",
                "General",
                "MOTD",
                "",
                ConfigValueKind.TEXT,
                List.of(),
                0,
                0,
                "Welcome",
                Optional.empty(),
                SettingAccess.EDITABLE));
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        guest = platform.players.join("Guest");
        vip = platform.players.join("Vip");
        platform.deniedNodesFor.put(guest.id(), List.of("admin", "settings", "maintenance", "maintenance.join"));
        platform.deniedNodesFor.put(vip.id(), List.of("admin", "settings", "maintenance"));
    }

    @Test
    void turningItOnKicksOnlyThoseWhoMayNotJoinAndRefusesThemAfterwards() {
        Result<Reply> on =
                platform.commands.runAsConsole("cc-maintenance", Map.of("state", "on", "message", "Back soon"));

        assertThat(on.value().text().orElseThrow()).contains("1").contains("2");
        assertThat(platform.admin.kicked).containsExactly(guest.id() + ":Back soon");
        assertThat(platform.joins.connect(guest.id(), "Guest")).contains("Back soon");
        assertThat(platform.joins.connect(vip.id(), "Vip")).isEmpty();
        assertThat(platform.joins.connect(admin.id(), "Admin")).isEmpty();

        platform.commands.runAsConsole("cc-maintenance", Map.of("state", "off"));
        assertThat(platform.joins.connect(guest.id(), "Guest")).isEmpty();
    }

    @Test
    void nobodyElseIsKickedOnceMaintenanceIsTurnedOffDuringTheKicks() {
        secondGuest();
        platform.admin.onKick = () -> api().setMaintenance(false, ServerApi.MaintenanceOptions.DEFAULT);

        api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);

        assertThat(api().maintenance().on()).isFalse();
        assertThat(platform.admin.kicked).hasSize(1);
    }

    @Test
    void turningItOffAndOnAgainDuringTheKicksLeavesTheRestToTheSecondCall() {
        secondGuest();
        platform.admin.onKick = () -> {
            platform.admin.onKick = () -> {};
            api().setMaintenance(false, ServerApi.MaintenanceOptions.DEFAULT);
            api().setMaintenance(true, new ServerApi.MaintenanceOptions("Second", "", Optional.empty()));
        };

        api().setMaintenance(true, new ServerApi.MaintenanceOptions("First", "", Optional.empty()));

        assertThat(platform.admin.kicked)
                .filteredOn(kick -> kick.endsWith(":First"))
                .hasSize(1);
        assertThat(platform.admin.kicked)
                .filteredOn(kick -> kick.endsWith(":Second"))
                .hasSize(2);
    }

    @Test
    void whoeverTurnedItOnIsToldThatItWasTurnedOffMeanwhileAndHowManyWereKicked() {
        secondGuest();
        platform.admin.onKick = () -> api().setMaintenance(false, ServerApi.MaintenanceOptions.DEFAULT);

        Result<String> answer = api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);

        assertThat(answer.value()).contains("turned off").contains("1").doesNotContain("mode is on");
        assertThat(platform.log.lines).noneMatch(line -> line.contains("Maintenance mode is on"));
    }

    @Test
    void turningItOffDuringTheLastKickIsToldToo() {
        platform.admin.onKick = () -> api().setMaintenance(false, ServerApi.MaintenanceOptions.DEFAULT);

        Result<String> answer = api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);

        assertThat(answer.value()).contains("turned off").contains("1").doesNotContain("mode is on");
        assertThat(platform.log.lines).noneMatch(line -> line.contains("Maintenance mode is on"));
    }

    private void secondGuest() {
        PlayerInfo other = platform.players.join("Other");
        platform.deniedNodesFor.put(other.id(), List.of("admin", "settings", "maintenance", "maintenance.join"));
    }

    @Test
    void anEmptyMessageUsesTheDefaultText() {
        platform.commands.runAsConsole("cc-maintenance", Map.of("state", "on"));

        assertThat(platform.joins.connect(guest.id(), "Guest").orElseThrow()).contains("maintenance");
    }

    @Test
    void theMaintenanceMotdIsSwappedInAndPutBack() {
        platform.commands.runAsConsole("cc-maintenance", Map.of("state", "on", "motd", "Closed"));
        assertThat(motd()).isEqualTo("Closed");
        assertThat(platform.maintenance.state.savedMotd()).contains("Welcome");

        platform.commands.runAsConsole("cc-maintenance", Map.of("state", "off"));
        assertThat(motd()).isEqualTo("Welcome");
        assertThat(platform.maintenance.state.savedMotd()).isEmpty();
    }

    @Test
    void itTurnsItselfOffWhenTheTimeIsUp() {
        platform.commands.runAsConsole("cc-maintenance", Map.of("state", "on", "motd", "Closed", "for", "30m"));
        platform.scheduler.runAll();
        assertThat(api().maintenance().on()).isTrue();

        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(31));
        platform.scheduler.runAll();

        assertThat(api().maintenance().on()).isFalse();
        assertThat(motd()).isEqualTo("Welcome");
    }

    @Test
    void commandsCheckTheirArguments() {
        assertThat(platform.commands
                        .runAsConsole("cc-maintenance", Map.of("state", "maybe"))
                        .error()
                        .code())
                .isEqualTo("Maintenance.BadState");
        assertThat(platform.commands
                        .runAsConsole("cc-maintenance", Map.of("state", "on", "for", "soon"))
                        .error()
                        .code())
                .isEqualTo("Maintenance.BadLength");
        assertThat(platform.commands
                        .runAsConsole("cc-maintenance", Map.of("state", "off"))
                        .error()
                        .code())
                .isEqualTo("Maintenance.AlreadyOff");
        assertThat(platform.commands
                        .runAsConsole("cc-maintenance", Map.of("state", "status"))
                        .value()
                        .text())
                .isPresent();
        assertThat(platform.commands
                        .run("cc-maintenance", guest, Map.of("state", "on"))
                        .error()
                        .code())
                .isEqualTo("Maintenance.Forbidden");
    }

    @Test
    void theApiActsWithThePlayersRights() {
        ServerApi server = api();
        Result<String> refused =
                server.actingFor(guest.id()).setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);
        assertThat(refused.error().code()).isEqualTo("Maintenance.Forbidden");

        platform.deniedNodesFor.put(guest.id(), List.of("admin", "settings", "maintenance.join"));
        Result<String> allowed = server.actingFor(guest.id())
                .setMaintenance(true, new ServerApi.MaintenanceOptions("Later", "", Optional.of(Duration.ofHours(1))));

        assertThat(allowed.isSuccess()).isTrue();
        ServerApi.Maintenance state = server.maintenance();
        assertThat(state.on()).isTrue();
        assertThat(state.message()).isEqualTo("Later");
        assertThat(state.until()).contains(platform.clock.now.plus(Duration.ofHours(1)));
        assertThat(platform.admin.kicked).isEmpty();
    }

    @Test
    void rollingBackTurningItOnTurnsItOff() {
        api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);
        HistoryApi history = ControlCoreApi.get().history();
        HistoryApi.Change change =
                history.list(Optional.of(HistoryApi.Kind.MAINTENANCE), "", 5).getFirst();

        assertThat(history.rollback(change.id()).isSuccess()).isTrue();
        assertThat(api().maintenance().on()).isFalse();
    }

    @Test
    void automationCanTurnItOnAndOff() {
        var rules = ControlCoreApi.get().rules();
        var saved = rules.save(
                Optional.empty(),
                new net.ofatech.controlcore.api.RulesApi.Form(
                        "Close",
                        "every-minutes",
                        "1",
                        "none",
                        "",
                        List.of(new net.ofatech.controlcore.api.RulesApi.Step("maintenance-on", "Closed for tonight")),
                        ""));

        assertThat(rules.test(saved.value()).isSuccess()).isTrue();
        assertThat(api().maintenance().on()).isTrue();
        assertThat(platform.admin.kicked).containsExactly(guest.id() + ":Closed for tonight");
    }

    @Test
    void onlyAdminsChangeTheMotdAndOthersAreTold() {
        platform.deniedNodesFor.put(guest.id(), List.of("admin", "settings", "maintenance.join"));

        Result<String> on = api().actingFor(guest.id())
                .setMaintenance(true, new ServerApi.MaintenanceOptions("Later", "Closed", Optional.empty()));

        assertThat(on.isSuccess()).isTrue();
        assertThat(on.value()).contains("only admins");
        assertThat(motd()).isEqualTo("Welcome");
        assertThat(platform.maintenance.state.savedMotd()).isEmpty();
    }

    @Test
    void maintenanceIsSavedBeforeTheMotdIsWritten() {
        platform.maintenance.failWrites = true;

        api().setMaintenance(true, new ServerApi.MaintenanceOptions("", "Closed", Optional.empty()));
        assertThat(platform.serverConfig.writes).isEmpty();
        assertThat(motd()).isEqualTo("Welcome");

        platform.maintenance.failWrites = false;
        platform.clock.now = platform.clock.now.plusSeconds(61);
        platform.scheduler.runAll();

        assertThat(platform.maintenance.state.savedMotd()).contains("Welcome");
        assertThat(motd()).isEqualTo("Closed");
    }

    @Test
    void aSlowDiskKeepsNeitherTheAdminNorAJoinWaiting() throws Exception {
        CountDownLatch disk = new CountDownLatch(1);
        platform.maintenance.block = disk;
        platform.scheduler.apartOnThreads = true;

        api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);

        assertThat(platform.joins.connect(guest.id(), "Guest")).isPresent();
        assertThat(platform.maintenance.state.on()).isFalse();
        disk.countDown();
        joinApart();
        assertThat(platform.maintenance.state.on()).isTrue();
    }

    @Test
    void anOlderStateNeverLandsOnANewerOne() throws Exception {
        CountDownLatch disk = new CountDownLatch(1);
        platform.maintenance.block = disk;
        platform.scheduler.apartOnThreads = true;

        api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);
        assertThat(platform.maintenance.writing.await(5, TimeUnit.SECONDS)).isTrue();
        api().setMaintenance(false, ServerApi.MaintenanceOptions.DEFAULT);
        disk.countDown();
        joinApart();

        assertThat(platform.maintenance.state.on()).isFalse();
        assertThat(platform.maintenance.state.since()).isEmpty();
    }

    @Test
    void aMotdStillWaitingIsNotSetOnceMaintenanceIsOffAgain() {
        platform.scheduler.holdApart = true;
        api().setMaintenance(true, new ServerApi.MaintenanceOptions("", "Closed", Optional.empty()));
        api().setMaintenance(false, ServerApi.MaintenanceOptions.DEFAULT);

        platform.scheduler.held.forEach(Runnable::run);

        assertThat(motd()).isEqualTo("Welcome");
        assertThat(platform.maintenance.state.on()).isFalse();
    }

    @Test
    void shutdownWritesTheLastState() {
        platform.scheduler.holdApart = true;
        api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);

        runtime.shutdown();

        assertThat(platform.maintenance.state.on()).isTrue();
    }

    @Test
    void aFileThatCannotBeSavedIsReportedToTheAdmin() {
        platform.maintenance.readOnly = true;

        assertThat(api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT)
                        .isFailure())
                .isTrue();
    }

    private void joinApart() throws InterruptedException {
        for (Thread thread : platform.scheduler.threads) {
            thread.join(Duration.ofSeconds(10));
        }
    }

    @Test
    void aBrokenJoinCheckRefusesWhileMaintenanceIsOnAndAllowsWhileOff() {
        platform.permissionsFail = true;
        assertThat(platform.joins.connect(guest.id(), "Guest")).isEmpty();

        platform.permissionsFail = false;
        api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);
        platform.permissionsFail = true;

        assertThat(platform.joins.connect(admin.id(), "Admin").orElseThrow()).contains("try again later");
    }

    @Test
    void anUnreadableMaintenanceStateLetsAdminsInAndAsksOthersToTryLater() throws Exception {
        platform.maintenance.failReads = true;
        forgetLoadedState();

        assertThat(platform.joins.connect(admin.id(), "Admin")).isEmpty();
        assertThat(platform.joins.connect(guest.id(), "Guest").orElseThrow()).contains("try again later");
    }

    private static void forgetLoadedState() throws IllegalAccessException {
        Object server = ControlCoreApi.get().server();
        for (Field field : server.getClass().getDeclaredFields()) {
            if (field.getType() == MaintenanceService.class) {
                field.setAccessible(true);
                Object service = field.get(server);
                for (Field cached : MaintenanceService.class.getDeclaredFields()) {
                    if (cached.getType() == MaintenanceState.class) {
                        cached.setAccessible(true);
                        cached.set(service, null);
                        return;
                    }
                }
            }
        }
        throw new IllegalStateException("no MaintenanceService in " + server.getClass());
    }

    private static ServerApi api() {
        return ControlCoreApi.get().server();
    }

    private String motd() {
        return platform.serverConfig.entry("MOTD").orElseThrow().value();
    }

    @Test
    void aRetryThatThrowsDoesNotSkipTheTimedOff() {
        platform.maintenance.failWrites = true;
        api().setMaintenance(true, new ServerApi.MaintenanceOptions("", "", Optional.of(Duration.ofMinutes(1))));
        platform.maintenance.failWrites = false;
        platform.maintenance.saveThrows = new InternalError("vm");
        platform.scheduler.holdApart = true;

        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(2));
        try {
            platform.scheduler.runAll();
        } catch (InternalError expected) {
            // Passed on to the scheduler, after the timed work.
        }

        platform.maintenance.saveThrows = null;
        assertThat(platform.joins.connect(guest.id(), "Guest")).isEmpty();
    }

    @Test
    void aStopDoesNotWaitForAHungDisk() {
        CountDownLatch disk = new CountDownLatch(1);
        platform.maintenance.block = disk;
        platform.scheduler.holdApart = true;
        api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);

        runtime.shutdown();

        assertThat(platform.maintenance.state.on()).isFalse();
        assertThat(platform.log.contains("The maintenance state was not written"))
                .isTrue();
        disk.countDown();
    }

    @Test
    void aStateThatCannotBeSavedIsShownOnThePageAndHealthUntilItIs() {
        AtomicInteger changes = new AtomicInteger();
        platform.maintenance.failWrites = true;
        ControlCoreApi.get().controlPanel().open(admin.id(), ControlPanelRequest.ALL);
        platform.controlPanel.lastContent.players().orElseThrow().onChange(changes::incrementAndGet);

        api().setMaintenance(true, ServerApi.MaintenanceOptions.DEFAULT);

        assertThat(changes).hasPositiveValue();
        assertThat(maintenanceStatus()).contains("Not saved yet");
        assertThat(health()).contains("Not saved yet");

        platform.maintenance.failWrites = false;
        platform.clock.now = platform.clock.now.plusSeconds(61);
        platform.scheduler.runAll();

        assertThat(maintenanceStatus()).doesNotContain("Not saved yet");
        assertThat(health()).doesNotContain("Not saved yet");
    }

    @Test
    void anMotdThatCannotBeSetIsSaid() {
        platform.serverConfig.failWrites = true;

        api().setMaintenance(true, new ServerApi.MaintenanceOptions("", "Closed", Optional.empty()));

        assertThat(maintenanceStatus()).contains("MOTD could not be set");
        assertThat(health()).contains("MOTD could not be set");
    }

    private String maintenanceStatus() {
        ControlCoreApi.get().controlPanel().open(admin.id(), ControlPanelRequest.ALL);
        return platform.controlPanel.lastContent.maintenance().orElseThrow().status();
    }

    private String health() {
        return ControlCoreApi.get().health().sections().toString();
    }

    @Test
    void onlyWhoMayManageHearsWhatWentWrong() {
        api().setMaintenance(true, new ServerApi.MaintenanceOptions("", "Closed", Optional.empty()));
        platform.serverConfig.failWrites = true;
        platform.maintenance.failWrites = true;
        api().setMaintenance(false, ServerApi.MaintenanceOptions.DEFAULT);

        assertThat(statusFor(guest))
                .contains("on")
                .doesNotContain("Not saved yet")
                .doesNotContain("MOTD could not be put back");
        assertThat(statusFor(admin)).contains("Not saved yet").contains("MOTD could not be put back");
        assertThat(platform.commands
                        .runAsConsole("cc-maintenance", Map.of("state", "status"))
                        .value()
                        .text()
                        .orElseThrow())
                .contains("Not saved yet");
    }

    private String statusFor(PlayerInfo sender) {
        return platform.commands
                .run("cc-maintenance", sender, Map.of("state", "status"))
                .value()
                .text()
                .orElseThrow();
    }

    @Test
    void theMotdIsNotCalledFailedWhileItIsBeingWritten() {
        StringBuilder during = new StringBuilder();
        platform.serverConfig.onWrite = () -> during.append(health());

        api().setMaintenance(true, new ServerApi.MaintenanceOptions("", "Closed", Optional.empty()));

        assertThat(during).isNotEmpty().doesNotContain("MOTD could not be set");
    }

    @Test
    void aMotdThatCouldNotBePutBackIsTriedAgainAMinuteLater() {
        api().setMaintenance(true, new ServerApi.MaintenanceOptions("", "Closed", Optional.empty()));
        platform.serverConfig.failWrites = true;
        api().setMaintenance(false, ServerApi.MaintenanceOptions.DEFAULT);
        platform.serverConfig.failWrites = false;

        platform.scheduler.runAll();
        assertThat(motd()).isEqualTo("Closed");
        platform.clock.now = platform.clock.now.plusSeconds(61);
        platform.scheduler.runAll();

        assertThat(motd()).isEqualTo("Welcome");
        assertThat(platform.maintenance.state.savedMotd()).isEmpty();
        assertThat(health()).doesNotContain("MOTD could not be put back");
    }

    @Test
    void aMotdSomebodyElseChangedSinceIsNotPutBack() {
        api().setMaintenance(true, new ServerApi.MaintenanceOptions("", "Closed", Optional.empty()));
        platform.serverConfig.failWrites = true;
        api().setMaintenance(false, ServerApi.MaintenanceOptions.DEFAULT);
        platform.serverConfig.failWrites = false;
        platform.serverConfig.write("MOTD", "Theirs");

        platform.clock.now = platform.clock.now.plusSeconds(61);
        platform.scheduler.runAll();

        assertThat(motd()).isEqualTo("Theirs");
        assertThat(health()).doesNotContain("MOTD could not be put back");
    }

    @Test
    void anOldMotdThatCannotBePutBackIsNotCalledOneThatCouldNotBeSet() {
        api().setMaintenance(true, new ServerApi.MaintenanceOptions("", "Closed", Optional.empty()));
        platform.serverConfig.failWrites = true;

        api().setMaintenance(false, ServerApi.MaintenanceOptions.DEFAULT);

        assertThat(statusFor(admin)).contains("MOTD could not be put back").doesNotContain("could not be set");
    }

    static class MaintenanceStartTest extends RuntimeTestBase {

        @Test
        void aMotdLeftBehindByACrashIsPutBackAtStart() {
            platform.serverConfig.entries.add(new ConfigEntry(
                    "MOTD",
                    "General",
                    "MOTD",
                    "",
                    ConfigValueKind.TEXT,
                    List.of(),
                    0,
                    0,
                    "Closed",
                    Optional.empty(),
                    SettingAccess.EDITABLE));
            platform.maintenance.state = new MaintenanceState(
                    false, "", "Closed", Optional.empty(), Optional.empty(), Optional.of("Welcome"));

            runtime.setup();
            runtime.start();

            assertThat(platform.serverConfig.entry("MOTD").orElseThrow().value())
                    .isEqualTo("Welcome");
            assertThat(platform.maintenance.state.savedMotd()).isEmpty();
        }

        @Test
        void theScreenTakesAnyLengthTheCommandTakes() {
            runtime.setup();
            runtime.start();
            var admin = platform.players.join("Admin");
            platform.commands.run(COMMAND, admin, java.util.Map.of());
            var view = platform.controlPanel.lastContent.maintenance().orElseThrow();

            assertThat(view.turnOn("", "", "soon").error().code()).isEqualTo("Maintenance.BadLength");
            assertThat(view.turnOn("", "", "3d").isSuccess()).isTrue();

            assertThat(platform.maintenance.state.until().orElseThrow())
                    .isEqualTo(platform.clock.now.plus(java.time.Duration.ofDays(3)));
        }

        @Test
        void aMotdStillWaitingToBePutBackIsKeptWhenMaintenanceTurnsOnAgain() {
            platform.serverConfig.entries.add(new ConfigEntry(
                    "MOTD",
                    "General",
                    "MOTD",
                    "",
                    ConfigValueKind.TEXT,
                    List.of(),
                    0,
                    0,
                    "Closed",
                    Optional.empty(),
                    SettingAccess.EDITABLE));
            platform.maintenance.state = new MaintenanceState(
                    false, "", "Closed", Optional.empty(), Optional.empty(), Optional.of("Welcome"));
            platform.serverConfig.failWrites = true;
            runtime.setup();
            runtime.start();
            platform.serverConfig.failWrites = false;

            ControlCoreApi.get()
                    .server()
                    .setMaintenance(true, new ServerApi.MaintenanceOptions("", "Closed again", Optional.empty()));

            assertThat(platform.maintenance.state.savedMotd()).contains("Welcome");
        }

        private void motdIs(String value) {
            platform.serverConfig.entries.add(new ConfigEntry(
                    "MOTD",
                    "General",
                    "MOTD",
                    "",
                    ConfigValueKind.TEXT,
                    List.of(),
                    0,
                    0,
                    value,
                    Optional.empty(),
                    SettingAccess.EDITABLE));
        }

        private String motdAfterAStartWithMaintenanceOn(String onTheServer) {
            motdIs(onTheServer);
            platform.maintenance.state = new MaintenanceState(
                    true, "", "Closed", Optional.empty(), Optional.empty(), Optional.of("Welcome"));

            runtime.setup();
            runtime.start();

            return platform.serverConfig.entry("MOTD").orElseThrow().value();
        }

        @Test
        void aMaintenanceMotdNeverSetIsSetAtStart() {
            assertThat(motdAfterAStartWithMaintenanceOn("Welcome")).isEqualTo("Closed");
        }

        @Test
        void aMotdAnAdminChangedMeanwhileIsLeftAlone() {
            assertThat(motdAfterAStartWithMaintenanceOn("Mine")).isEqualTo("Mine");
        }
    }
}
