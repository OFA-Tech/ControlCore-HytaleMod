package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.application.keymaps.KeymapRegistry;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.keys.CustomKeyBind;
import net.ofatech.controlcore.domain.model.keys.GameActionMode;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TemplateRuntimeTest extends RuntimeTestBase {

    private static final String WELCOME = "controlcore:welcome-message";

    private PlayerInfo admin;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        ok(run("cc-set", Map.of("id", WELCOME, "value", "Template hello")));
        ok(run("cc-set", Map.of("id", "server:server-name", "value", "Template server")));
        ok(run("cc-perm", Map.of("target", WELCOME, "side", "both", "node", "staff.secret")));
        ok(run("cc-snapshot-save", Map.of("name", "full", "parts", "config+settings+keys+permissions+mods+players")));
    }

    @Test
    void anExportHoldsNoNamesNoPlayerDataAndOnlyTheNamedMods() throws IOException {
        ok(run("cc-snapshot-export", Map.of("name", "full", "parts", "config+settings:controlcore+permissions")));

        String file = Files.readString(exported("full"));

        assertThat(file)
                .contains("controlcore-template", "Template hello", "Template server")
                .doesNotContain("\"Admin\"", admin.id().value().toString(), "server:password");
    }

    @Test
    void anExportRefusesPlayersUnnamedModsAndNonAdmins() {
        assertThat(code(run("cc-snapshot-export", Map.of("name", "full", "parts", "players"))))
                .isEqualTo("Snapshots.TemplatePlayers");
        assertThat(code(run("cc-snapshot-export", Map.of("name", "full", "parts", "settings"))))
                .isEqualTo("Snapshots.TemplateMods");
        assertThat(code(run("cc-snapshot-export", Map.of("name", "full", "parts", "settings:nobody"))))
                .isEqualTo("Snapshots.TemplateNotHeld");

        PlayerInfo keeper = platform.players.join("Keeper");
        platform.deniedNodesFor.put(keeper.id(), List.of("settings", "admin"));
        assertThat(code(platform.commands.run("cc-snapshot-export", keeper, Map.of("name", "full"))))
                .isEqualTo("Snapshots.TemplateForbidden");
        assertThat(code(platform.commands.run("cc-snapshot-import", keeper, Map.of("file", "full"))))
                .isEqualTo("Snapshots.TemplateForbidden");
        assertThat(exported("full")).doesNotExist();
    }

    @Test
    void anImportIsShownFirstAndSavesASnapshotWithoutChangingAnything() throws IOException {
        ok(run("cc-snapshot-export", Map.of("name", "full", "parts", "config+settings:controlcore+permissions+mods")));
        offer("full", Files.readString(exported("full")));
        ok(run("cc-set", Map.of("id", WELCOME, "value", "Live hello")));

        String preview = ok(run("cc-snapshot-import", Map.of("file", "full", "name", "brought")));

        assertThat(preview).contains("Template hello", "permissions", "--confirm=yes");
        assertThat(platform.snapshots.snapshots).doesNotContainKey("brought");

        ok(run("cc-snapshot-import", Map.of("file", "full", "name", "brought", "confirm", "yes")));

        Snapshot brought = platform.snapshots.find("brought").orElseThrow();
        assertThat(brought.parts()).containsExactlyInAnyOrder(Snapshot.Part.CONFIG, Snapshot.Part.SETTINGS);
        assertThat(brought.permissions()).isEmpty();
        assertThat(ok(run("cc-get", Map.of("id", WELCOME)))).contains("Live hello");
        assertThat(code(run("cc-snapshot-import", Map.of("file", "full", "name", "brought", "confirm", "yes"))))
                .isEqualTo("Snapshots.TemplateExists");
        assertThat(net.ofatech.controlcore.api.ControlCoreApi.get()
                        .history()
                        .list(Optional.of(net.ofatech.controlcore.api.HistoryApi.Kind.SNAPSHOT_FILE), "", 9))
                .extracting(entry -> entry.who() + " " + entry.after())
                .containsExactlyInAnyOrder("Admin Exported to a file", "Admin Imported from a file");
    }

    @Test
    void anImportNeverBringsAKeyThatRunsAsTheServerAndKeepsTheLocalOnes() throws IOException {
        serverBind("theirs", "ctrl+f", "op add Mallory");
        ok(run("cc-snapshot-save", Map.of("name", "keys", "parts", "keys")));
        ok(run("cc-snapshot-export", Map.of("name", "keys")));
        offer("keys", Files.readString(exported("keys")));
        ok(run("cc-keybind-remove", Map.of("name", "theirs")));
        serverBind("ours", "ctrl+g", "say hi");

        ok(run("cc-snapshot-import", Map.of("file", "keys", "name", "brought", "confirm", "yes")));

        assertThat(platform.snapshots.find("brought").orElseThrow().customBinds())
                .isEmpty();
        ok(run("cc-snapshot-restore", Map.of("name", "brought", "confirm", "yes")));
        assertThat(platform.customKeyBinds.all())
                .extracting(CustomKeyBind::name)
                .containsExactly("ours");
    }

    @Test
    void aFolderPathNeitherLeavesNorArrives() throws IOException {
        ok(run("cc-snapshot-save", Map.of("name", "paths", "parts", "config")));
        Snapshot saved = platform.snapshots.find("paths").orElseThrow();
        Map<String, String> config = new java.util.HashMap<>(saved.config());
        config.put("server:backup.directory", "D:/private");
        Snapshot with = new Snapshot(
                "paths",
                saved.createdAt(),
                "",
                saved.parts(),
                saved.mods(),
                config,
                saved.settings(),
                saved.serverKeys(),
                saved.customBinds(),
                saved.gameActions(),
                saved.permissions(),
                saved.modsEnabled(),
                saved.players(),
                saved.announcements(),
                false,
                saved.partial(),
                saved.settingLayers());
        platform.snapshots.save(with);
        ok(run("cc-snapshot-export", Map.of("name", "paths")));
        assertThat(Files.readString(exported("paths"))).doesNotContain("D:/private");

        // Written without the export's filter, as a file someone made by hand.
        new net.ofatech.controlcore.infrastructure.persistence.JsonSnapshotTemplates(platform.templates, platform.log)
                .write(with);
        offer("paths", Files.readString(exported("paths")));
        ok(run("cc-snapshot-import", Map.of("file", "paths", "name", "brought", "confirm", "yes")));

        assertThat(platform.snapshots.find("brought").orElseThrow().config())
                .doesNotContainKey("server:backup.directory");
    }

    @Test
    void aSetPasswordNeverEntersASnapshotOrLeavesOrArrivesInAFile() throws IOException {
        platform.serverConfig.setPassword();
        assertThat(ok(run("cc-get", Map.of("id", "server:password")))).contains("Set (private server)");

        ok(run("cc-snapshot-save", Map.of("name", "locked", "parts", "config")));
        Snapshot saved = platform.snapshots.find("locked").orElseThrow();
        assertThat(saved.config()).containsKey("server:server-name").doesNotContainKey("server:password");

        // A snapshot file edited by hand.
        Snapshot edited = withConfig(saved, "server:password", "hunter2");
        platform.snapshots.save(edited);
        ok(run("cc-snapshot-export", Map.of("name", "locked")));
        assertThat(Files.readString(exported("locked"))).doesNotContain("hunter2", "server:password");

        write(edited);
        offer("locked", Files.readString(exported("locked")));
        ok(run("cc-snapshot-import", Map.of("file", "locked", "name", "brought", "confirm", "yes")));

        assertThat(platform.snapshots.find("brought").orElseThrow().config()).doesNotContainKey("server:password");
    }

    @Test
    void aLaterRestoreOfAnImportLeavesThisServersOwnServerKeysAsTheyAreThen() throws IOException {
        ok(run("cc-snapshot-save", Map.of("name", "keys", "parts", "keys")));
        Snapshot saved = platform.snapshots.find("keys").orElseThrow();
        write(withBinds(
                saved,
                Map.of("custom:ours", "ctrl+p"),
                List.of(new CustomKeyBind("ours", "ctrl+k", "say theirs", false))));
        offer("keys", Files.readString(exported("keys")));
        serverBind("ours", "ctrl+g", "say hi");
        serverBind("gone", "ctrl+h", "say bye");
        ok(run("cc-snapshot-import", Map.of("file", "keys", "name", "brought", "confirm", "yes")));
        ok(run("cc-keybind-remove", Map.of("name", "gone")));
        serverBind("added", "ctrl+j", "say new");

        String restored = ok(run("cc-snapshot-restore", Map.of("name", "brought")));

        assertThat(restored).contains("0 failed");
        assertThat(platform.customKeyBinds.all())
                .extracting(bind -> bind.name() + " " + bind.command() + " " + bind.runAsServer())
                .containsExactlyInAnyOrder("ours say hi true", "added say new true");
    }

    @Test
    void theImportPreviewShowsTheCommandOfEveryNewKeyHoweverManyThereAre() throws IOException {
        ok(run("cc-snapshot-save", Map.of("name", "keys", "parts", "keys")));
        List<CustomKeyBind> many = new java.util.ArrayList<>();
        for (int i = 0; i < 90; i++) {
            many.add(new CustomKeyBind("k" + i, "ctrl+f", "say n" + i + "\nend", false));
        }
        write(withBinds(platform.snapshots.find("keys").orElseThrow(), Map.of(), many));
        offer("keys", Files.readString(exported("keys")));

        String preview = ok(run("cc-snapshot-import", Map.of("file", "keys", "name", "brought")));

        assertThat(preview).contains("/say n0 end", "/say n89 end").doesNotContain("\nend");
    }

    @Test
    void secretNamedSettingsStayOutOfTheFileAndAreNotResetByARestore() throws IOException {
        var settings = service(SettingsRegistry.class);
        SettingId token = SettingId.of("homes:api-token");
        SettingId hook = SettingId.of("homes:webhook-url");
        SettingId plain = SettingId.of("homes:greeting");
        settings.register(SettingDefinition.server("homes", "api-token", SettingType.text(30), "usual"))
                .value();
        settings.register(SettingDefinition.player("homes", "webhook-url", SettingType.text(30), "usual")
                        .layered())
                .value();
        settings.register(SettingDefinition.server("homes", "greeting", SettingType.text(30), "usual"))
                .value();
        settings.write(token, Optional.empty(), "tok-first").value();
        settings.writeServerDefault(hook, "hook-first").value();
        settings.write(plain, Optional.empty(), "hello").value();
        ok(run("cc-snapshot-save", Map.of("name", "homes", "parts", "settings:homes")));

        String reply = ok(run("cc-snapshot-export", Map.of("name", "homes", "parts", "settings:homes")));
        String file = Files.readString(exported("homes"));

        assertThat(reply).contains("password, key or token are left out");
        assertThat(file).contains("hello").doesNotContain("tok-first", "hook-first", "api-token", "webhook-url");

        // A file edited by hand, or written before secrets were left out.
        write(platform.snapshots.find("homes").orElseThrow());
        offer("homes", Files.readString(exported("homes")));
        ok(run("cc-snapshot-import", Map.of("file", "homes", "name", "brought", "confirm", "yes")));
        Snapshot brought = platform.snapshots.find("brought").orElseThrow();
        assertThat(brought.settings()).containsOnlyKeys("homes:greeting");
        assertThat(brought.settingLayers().orElseThrow()).doesNotContainKey("homes:webhook-url");

        settings.write(token, Optional.empty(), "tok-here").value();
        settings.writeServerDefault(hook, "hook-here").value();
        settings.write(plain, Optional.empty(), "bye").value();
        ok(run("cc-snapshot-restore", Map.of("name", "brought")));

        assertThat(settings.read(plain, Optional.empty()).value().value()).isEqualTo("hello");
        assertThat(settings.read(token, Optional.empty()).value().value()).isEqualTo("tok-here");
        assertThat(settings.serverDefault(hook)).contains("hook-here");
    }

    @Test
    void restoringAnImportKeepsTheGameActionModeOfThisServersOwnServerKeys() throws IOException {
        ok(run("cc-snapshot-save", Map.of("name", "keys", "parts", "keys")));
        ok(run("cc-snapshot-export", Map.of("name", "keys")));
        offer("keys", Files.readString(exported("keys")));
        ok(run("cc-snapshot-import", Map.of("file", "keys", "name", "brought", "confirm", "yes")));
        serverBind("ours", "ctrl+g", "say hi");
        ok(run("cc-key-game-action", Map.of("id", "custom:ours", "mode", "keep")));

        ok(run("cc-snapshot-restore", Map.of("name", "brought")));

        assertThat(service(KeymapRegistry.class).gameAction(SettingId.of("custom:ours")))
                .isEqualTo(GameActionMode.KEEP);
    }

    private void serverBind(String name, String keys, String command) {
        ok(run("cc-keybind-add-server", Map.of("name", name, "keys", keys, "command", command)));
    }

    private void write(Snapshot content) {
        new net.ofatech.controlcore.infrastructure.persistence.JsonSnapshotTemplates(platform.templates, platform.log)
                .write(content);
    }

    private static Snapshot withConfig(Snapshot from, String id, String value) {
        Map<String, String> config = new java.util.HashMap<>(from.config());
        config.put(id, value);
        return copy(from, config, from.serverKeys(), from.customBinds());
    }

    private static Snapshot withBinds(Snapshot from, Map<String, String> serverKeys, List<CustomKeyBind> binds) {
        return copy(from, from.config(), serverKeys, binds);
    }

    private static Snapshot copy(
            Snapshot from, Map<String, String> config, Map<String, String> serverKeys, List<CustomKeyBind> binds) {
        return new Snapshot(
                from.name(),
                from.createdAt(),
                "",
                from.parts(),
                from.mods(),
                config,
                from.settings(),
                serverKeys,
                binds,
                from.gameActions(),
                from.permissions(),
                from.modsEnabled(),
                from.players(),
                from.announcements(),
                false,
                from.partial(),
                from.settingLayers());
    }

    @Test
    void aBadFileIsRefusedAndNothingIsSaved() throws IOException {
        ok(run("cc-snapshot-export", Map.of("name", "full", "parts", "config")));
        String good = Files.readString(exported("full"));

        offer("newer", good.replaceFirst("\"format\": 1", "\"format\": 9"));
        offer("damaged", good.replace("Template server", "Edited server"));
        offer("other", "{\"hello\": 1}");
        offer("broken", "{");
        offer("huge", good + " ".repeat(1 << 20));

        assertThat(code(importing("newer"))).isEqualTo("Snapshots.TemplateNewer");
        assertThat(code(importing("damaged"))).isEqualTo("Snapshots.TemplateDamaged");
        assertThat(code(importing("other"))).isEqualTo("Snapshots.TemplateNotOne");
        assertThat(code(importing("broken"))).isEqualTo("Snapshots.TemplateNotOne");
        assertThat(code(importing("huge"))).isEqualTo("Snapshots.TemplateTooBig");
        assertThat(code(importing("../exports/full"))).isEqualTo("Snapshots.InvalidName");
        assertThat(code(importing("missing"))).isEqualTo("Snapshots.TemplateMissing");
        assertThat(platform.snapshots.snapshots).containsOnlyKeys("full");
    }

    private Result<Reply> importing(String file) {
        return run("cc-snapshot-import", Map.of("file", file, "name", "brought", "confirm", "yes"));
    }

    private Path exported(String name) {
        return platform.templates.resolve("exports").resolve(name + ".cc-template.json");
    }

    private void offer(String name, String content) throws IOException {
        Path imports = Files.createDirectories(platform.templates.resolve("imports"));
        Files.writeString(imports.resolve(name + ".cc-template.json"), content);
    }

    private Result<Reply> run(String command, Map<String, Object> args) {
        return platform.commands.run(command, admin, args);
    }

    private static String ok(Result<Reply> result) {
        assertThat(result.isSuccess()).as(String.valueOf(result)).isTrue();
        return result.value().text().orElse("");
    }

    private static String code(Result<Reply> result) {
        assertThat(result.isFailure()).as(String.valueOf(result)).isTrue();
        return result.error().code();
    }
}
