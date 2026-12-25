package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.ServerApi;
import net.ofatech.controlcore.domain.model.server.MaintenanceState;
import net.ofatech.controlcore.domain.model.serverconfig.ConfigEntry;
import net.ofatech.controlcore.domain.model.serverconfig.ConfigValueKind;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import org.junit.jupiter.api.Test;

class MaintenanceStartTest extends RuntimeTestBase {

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
        platform.maintenance.state =
                new MaintenanceState(false, "", "Closed", Optional.empty(), Optional.empty(), Optional.of("Welcome"));

        runtime.setup();
        runtime.start();

        assertThat(platform.serverConfig.entry("MOTD").orElseThrow().value()).isEqualTo("Welcome");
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
        platform.maintenance.state =
                new MaintenanceState(false, "", "Closed", Optional.empty(), Optional.empty(), Optional.of("Welcome"));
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
        platform.maintenance.state =
                new MaintenanceState(true, "", "Closed", Optional.empty(), Optional.empty(), Optional.of("Welcome"));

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
