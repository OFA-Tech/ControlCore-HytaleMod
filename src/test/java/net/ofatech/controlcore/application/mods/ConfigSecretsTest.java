package net.ofatech.controlcore.application.mods;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.keymaps.KeymapRegistry;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.mods.ModsView;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.fakes.FakeCustomKeyBindStore;
import net.ofatech.controlcore.fakes.FakeKeyBindStore;
import net.ofatech.controlcore.fakes.FakeKeyGameActionStore;
import net.ofatech.controlcore.fakes.FakeModCatalog;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.FakeSettingPermissionStore;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

/** Passwords and keys in another mod's config files are hidden by name, wherever an admin can read them. */
public class ConfigSecretsTest {

    public static final String SECRET = "hunter2-the-real-secret";

    /** What a mod keeps in a config file: some secrets, some plain values, some that only look alike. */
    public static final List<String> FILE = List.of(
            "port = 25565",
            "motd = Welcome",
            "database.host = localhost",
            "database.password = " + SECRET,
            "discord.webhookUrl = https://example.invalid/hooks/" + SECRET,
            "api_key = " + SECRET,
            "credentials.user = " + SECRET,
            "tokens = [\"" + SECRET + "\"]",
            "keyBinds.jump = F",
            "authors = [\"Someone\"]");

    public static final List<String> SHOWN = List.of(
            "port = 25565",
            "motd = Welcome",
            "database.host = localhost",
            "database.password = ******",
            "discord.webhookUrl = ******",
            "api_key = ******",
            "credentials.user = ******",
            "tokens = ******",
            "keyBinds.jump = F",
            "authors = [\"Someone\"]");

    /** The editor that every screen, command and API call reads other mods' files through, over a fake catalog. */
    public static ModsEditor editor(FakeModCatalog catalog, RecordingLog log, boolean admin) {
        DomainEventBus bus = new DomainEventBus(log);
        SettingsRegistry registry =
                new SettingsRegistry(new FakeSettingStore(), new FakePlayerData(), bus, bus, log, new ModNames());
        KeymapRegistry keys = new KeymapRegistry(
                new FakeKeyBindStore(),
                new FakeCustomKeyBindStore(),
                new FakeKeyGameActionStore(),
                new FakePlayerData(),
                (player, node) -> true,
                log,
                ChangeRecorder.NONE);
        SettingPermissionPolicy policy = new SettingPermissionPolicy(
                new FakeSettingPermissionStore(), (player, node) -> admin, registry, ChangeRecorder.NONE);
        return new ModsEditor(catalog, registry, keys, new ModNames(), policy, log, ChangeRecorder.NONE);
    }

    @Test
    void namesThatMustBeHidden() {
        for (String name : List.of(
                "password",
                "Password",
                "dbPassword",
                "db_password",
                "passwd",
                "pass",
                "pwd",
                "secret",
                "clientSecret",
                "token",
                "accessToken",
                "apiKey",
                "api_key",
                "key",
                "privateKey",
                "licenseKey",
                "sshkey",
                "webhook",
                "webhookUrl",
                "discordWebhook",
                "credential",
                "credentials",
                "auth",
                "authorization",
                "AUTH",
                "tokens[0]",
                "keys[0]",
                "pass[1]",
                "apiKeys[3]",
                "db.password",
                "db.host.password")) {
            assertThat(ConfigSecrets.looksSecret(name)).as(name).isTrue();
        }
    }

    @Test
    void anObjectNamedLikeASecretHidesEverythingInsideItButAKeyWordOnlyHidesItsOwnValue() {
        assertThat(ConfigSecrets.looksSecret("credentials.user")).isTrue();
        assertThat(ConfigSecrets.looksSecret("secrets.first.value")).isTrue();
        assertThat(ConfigSecrets.looksSecret("tokens[2].id")).isTrue();
        assertThat(ConfigSecrets.looksSecret("keyBinds.jump")).isFalse();
        assertThat(ConfigSecrets.looksSecret("auth.mode")).isFalse();
    }

    @Test
    void namesThatMustNotBeHidden() {
        for (String name : List.of(
                "name",
                "port",
                "enabled",
                "maxPlayers",
                "motd",
                "language",
                "host",
                "hostname",
                "url",
                "timeout",
                "color",
                "message",
                "keyboard",
                "author",
                "authors",
                "authority",
                "passenger",
                "monitor",
                "sessionLength",
                "database.host",
                "[0]",
                "")) {
            assertThat(ConfigSecrets.looksSecret(name)).as(name).isFalse();
        }
    }

    @Test
    void aLineIsHiddenByItsNameAndNeverByItsValue() {
        assertThat(ConfigSecrets.hide(List.of("name = hunter2", "password = hello", "(empty)", "... 9 more")))
                .containsExactly("name = hunter2", "password = ******", "(empty)", "... 9 more");
    }

    @Test
    void theEditorsViewHidesTheValuesOfEveryFileItReturns() {
        FakeModCatalog catalog = new FakeModCatalog();
        catalog.add("Acme:Base", false);
        catalog.files.put("Acme:Base", List.of(new ModCatalog.ConfigFile("config.json", FILE)));
        ModsView view = editor(catalog, new RecordingLog(), true).viewedBy(Optional.empty());

        List<ModCatalog.ConfigFile> files = view.configFiles("Acme:Base");

        assertThat(files).hasSize(1);
        assertThat(files.getFirst().name()).isEqualTo("config.json");
        assertThat(files.getFirst().lines()).isEqualTo(SHOWN);
    }

    @Test
    void readingTheFilesWritesNothingSecretToTheLog() {
        FakeModCatalog catalog = new FakeModCatalog();
        catalog.add("Acme:Base", false);
        catalog.files.put("Acme:Base", List.of(new ModCatalog.ConfigFile("config.json", FILE)));
        RecordingLog log = new RecordingLog();

        editor(catalog, log, true).viewedBy(Optional.empty()).configFiles("Acme:Base");

        assertThat(log.contains(SECRET)).isFalse();
    }
}
