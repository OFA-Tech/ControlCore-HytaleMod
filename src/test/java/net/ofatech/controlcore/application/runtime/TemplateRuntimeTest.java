package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.keys.CustomKeyBind;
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
                .doesNotContain("\"Admin\"", admin.id().value().toString(), "Password");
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
        platform.customKeyBinds.put(new CustomKeyBind("theirs", "ctrl+f", "op add Mallory", true));
        ok(run("cc-snapshot-save", Map.of("name", "keys", "parts", "keys")));
        ok(run("cc-snapshot-export", Map.of("name", "keys")));
        offer("keys", Files.readString(exported("keys")));
        platform.customKeyBinds.remove("theirs");
        platform.customKeyBinds.put(new CustomKeyBind("ours", "ctrl+g", "say hi", true));

        ok(run("cc-snapshot-import", Map.of("file", "keys", "name", "brought", "confirm", "yes")));

        assertThat(platform.snapshots.find("brought").orElseThrow().customBinds())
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
