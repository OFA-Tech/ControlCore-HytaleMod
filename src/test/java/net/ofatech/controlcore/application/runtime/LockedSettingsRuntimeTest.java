package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.SettingsApi;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** While the permission rules cannot be read, settings are for admins only. */
class LockedSettingsRuntimeTest extends RuntimeTestBase {

    private static final SettingId MOTD = SettingId.of("homes:motd");
    private static final String LOCKED = "Settings.PermissionsUnreadable";

    private PlayerInfo admin;
    private PlayerInfo bob;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        ControlCoreApi.get().settings().register(SettingDefinition.player("homes", "motd", SettingType.bool(), true));
        admin = platform.players.join("Admin");
        bob = platform.players.join("Bob");
        platform.deniedNodesFor.put(bob.id(), List.of("admin", "settings"));
        platform.settingPermissions.unreadable = true;
    }

    @Test
    void theApiRefusesAPlayerAndSaysAnAdminMustRepairTheFile() {
        SettingsApi asBob = ControlCoreApi.get().settings().actingFor(bob.id());
        var player = Optional.of(bob.id());

        assertThat(asBob.snapshot(SettingScope.PLAYER, player)).isEmpty();
        assertThat(asBob.read(MOTD, player).error().code()).isEqualTo(LOCKED);
        assertThat(asBob.write(MOTD, player, "false").error().code()).isEqualTo(LOCKED);
        assertThat(asBob.reset(MOTD, player).error().code()).isEqualTo(LOCKED);
        assertThat(ControlCoreApi.get()
                        .settings()
                        .actingFor(admin.id())
                        .write(MOTD, Optional.of(admin.id()), "false")
                        .isSuccess())
                .isTrue();
        assertThat(ControlCoreApi.get().settings().read(MOTD, player).isSuccess())
                .isTrue();

        platform.settingPermissions.unreadable = false;
        assertThat(asBob.write(MOTD, player, "false").isSuccess()).isTrue();
    }

    @Test
    void theCommandsSayTheSame() {
        assertThat(platform.commands
                        .run("cc-prefs", bob, Map.of())
                        .value()
                        .text()
                        .orElseThrow())
                .contains("an admin must repair");
        assertThat(platform.commands
                        .run("cc-pref", bob, Map.of("id", "homes:motd", "value", "off"))
                        .error()
                        .code())
                .isEqualTo(LOCKED);
        assertThat(platform.commands.run("cc-settings", bob, Map.of()).error().code())
                .isEqualTo(LOCKED);
        assertThat(platform.commands
                        .run("cc-perm", admin, Map.of("target", "homes:motd", "side", "both", "node", "x"))
                        .error()
                        .code())
                .isEqualTo(LOCKED);
    }

    @Test
    void healthNamesTheFile() {
        assertThat(ControlCoreApi.get().health().sections().toString())
                .contains("SettingPermissions.json can't be read")
                .contains("restart the server");
    }
}
