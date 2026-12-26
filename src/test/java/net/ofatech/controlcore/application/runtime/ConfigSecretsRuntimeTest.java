package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.mods.ConfigSecretsTest;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Every way an admin can read another mod's config files hides the passwords and keys. */
class ConfigSecretsRuntimeTest extends RuntimeTestBase {

    private static final String SECRET = ConfigSecretsTest.SECRET;

    private PlayerInfo admin;
    private PlayerInfo builder;

    @BeforeEach
    void startUp() {
        platform.modCatalog.add("Test:Base", false);
        platform.modCatalog.files.put(
                "Test:Base", List.of(new ModCatalog.ConfigFile("config.json", ConfigSecretsTest.FILE)));
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        builder = platform.players.join("Builder");
        platform.deniedNodesFor.put(builder.id(), List.of("settings", "admin"));
        platform.connectedPublisher.publish(new PlayerJoined(admin));
        platform.connectedPublisher.publish(new PlayerJoined(builder));
    }

    @Test
    void theCommandShowsTheFileWithSecretValuesHidden() {
        String shown = platform.commands
                .runAsConsole("cc-mod-configs", Map.of("mod", "Test:Base"))
                .value()
                .text()
                .orElseThrow();

        assertThat(shown).contains("config.json", "port = 25565", "database.password = ******");
        assertThat(shown).doesNotContain(SECRET);
    }

    @Test
    void theApiGivesAnAdminTheFileWithSecretValuesHidden() {
        var files = ControlCoreApi.get().mods().actingFor(admin.id()).configFiles("Test:Base");

        assertThat(files).hasSize(1);
        assertThat(files.getFirst().lines()).isEqualTo(ConfigSecretsTest.SHOWN);
    }

    @Test
    void thePanelGetsTheFileWithSecretValuesHidden() {
        platform.commands.run("cc-hub", admin, Map.of());

        var files = platform.controlPanel.lastContent.mods().configFiles("Test:Base");

        assertThat(files).hasSize(1);
        assertThat(files.getFirst().lines()).isEqualTo(ConfigSecretsTest.SHOWN);
    }

    @Test
    void aPlayerWhoIsNotAnAdminStillGetsNothingAtAll() {
        assertThat(ControlCoreApi.get().mods().actingFor(builder.id()).configFiles("Test:Base"))
                .isEmpty();
    }

    @Test
    void historyTheSnapshotsAndTheLogNeverHoldASecretValue() {
        platform.commands.runAsConsole("cc-mod-configs", Map.of("mod", "Test:Base"));
        ControlCoreApi.get().mods().actingFor(admin.id()).configFiles("Test:Base");
        platform.commands.run("cc-hub", admin, Map.of());
        platform.controlPanel.lastContent.mods().configFiles("Test:Base");

        assertThat(ControlCoreApi.get().history().list(Optional.empty(), "", 0).toString())
                .doesNotContain(SECRET);
        assertThat(platform.log.contains(SECRET)).isFalse();
        assertThat(ControlCoreApi.get().snapshots().list().toString()).doesNotContain(SECRET);
    }
}
