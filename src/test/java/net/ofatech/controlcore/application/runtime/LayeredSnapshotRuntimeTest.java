package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.DefaultsApi;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingLayers;
import net.ofatech.controlcore.infrastructure.persistence.JsonSnapshotStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LayeredSnapshotRuntimeTest extends RuntimeTestBase {

    private static final SettingId LIMIT = SettingId.of("homes:limit");
    private static final String UNKNOWN_WORLD = "not-loaded";

    @TempDir
    Path files;

    private PlayerInfo admin;
    private SettingsRegistry settings;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        settings = service(SettingsRegistry.class);
    }

    @Test
    void settingsRestoreExactlyWithoutTouchingPlayerValues() {
        registerLimit();
        writeLayers("4", "5");
        playerValue(6);
        save("layers", "settings:homes");
        writeLayers("7", "8");
        settings.writeWorld(LIMIT, "extra", "9").value();
        playerValue(10);

        assertThat(restore("layers")).contains("3 change(s), 0 failed");
        assertLayers("4", "5");
        assertThat(platform.settingLayers.get(LIMIT, SettingLayer.WORLD, "extra"))
                .isEmpty();
        assertThat(settings.read(LIMIT, Optional.of(admin.id())).value().value())
                .isEqualTo("10");
    }

    @Test
    void playersPartRestoresOnlyThePlayerOverride() {
        registerLimit();
        writeLayers("4", "5");
        playerValue(6);
        save("players", "players");
        writeLayers("7", "8");
        playerValue(10);

        assertThat(restore("players")).contains("1 change(s), 0 failed");
        assertLayers("7", "8");
        assertThat(settings.read(LIMIT, Optional.of(admin.id())).value().value())
                .isEqualTo("6");
    }

    @Test
    void savedAbsenceClearsBothLayersEvenForAModWithOnlyLayeredSettings() {
        registerLimit();
        save("empty", "settings:homes");
        writeLayers("4", "5");

        assertThat(restore("empty")).contains("2 change(s), 0 failed");
        assertThat(platform.settingLayers.all()).doesNotContainKey(LIMIT);
    }

    @Test
    void oldFileRestoresRegularSettingsAndLeavesLayersAloneEvenWhenMarkedAsAProfile() throws IOException {
        registerLimit();
        writeLayers("4", "5");
        try (var input = getClass().getResourceAsStream("/snapshots/before-layers.json")) {
            Files.copy(input, files.resolve("old.json"));
        }
        var disk = new JsonSnapshotStore(files, platform.log);
        platform.snapshots.save(disk.find("old").orElseThrow()).value();
        command(admin, "cc-profile-mark", Map.of("snapshot", "old"));
        disk.save(platform.snapshots.find("old").orElseThrow()).value();
        platform.snapshots.save(disk.find("old").orElseThrow()).value();

        command(admin, "cc-profile", Map.of("profile", "old"));
        assertThat(settings.read(SettingId.of("controlcore:welcome-message"), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("From the old file");
        assertLayers("4", "5");
    }

    @Test
    void profilePreviewAndSnapshotDiffShowTheStoredLayersAndTheFileUsesFormatTwo() throws IOException {
        registerLimit();
        writeLayers("4", "5");
        save("layers", "settings");
        command(admin, "cc-profile-mark", Map.of("snapshot", "layers"));
        var disk = new JsonSnapshotStore(files, platform.log);
        disk.save(platform.snapshots.find("layers").orElseThrow()).value();
        assertThat(Files.readString(files.resolve("layers.json"))).contains("\"format\": 2");
        platform.snapshots.save(disk.find("layers").orElseThrow()).value();
        writeLayers("7", "8");

        assertThat(command(admin, "cc-snapshot-diff", Map.of("name", "layers")))
                .contains("7 -> 4", UNKNOWN_WORLD, "8 -> 5");
        assertThat(command(admin, "cc-profile-preview", Map.of("profile", "layers")))
                .contains("7 -> 4", UNKNOWN_WORLD, "8 -> 5");
        command(admin, "cc-profile", Map.of("profile", "layers"));
        assertLayers("4", "5");
    }

    @Test
    void safetySnapshotUndoesTheRestoreExactlyAndRestoreDoesNotAddLayerHistory() {
        registerLimit();
        writeLayers("4", "5");
        settings.writeWorld(LIMIT, "old-only", "6").value();
        save("layers", "settings");
        writeLayers("7", "8");
        settings.resetWorld(LIMIT, "old-only").value();
        settings.writeWorld(LIMIT, "live-only", "9").value();
        var before = platform.settingLayers.all();
        long history = platform.changeLog.records.stream()
                .filter(r -> r.kind() == Kind.LAYER)
                .count();

        command(admin, "cc-snapshot-restore-safe", Map.of("name", "layers"));
        assertLayers("4", "5");
        restore("before-layers");
        assertThat(platform.settingLayers.all()).isEqualTo(before);
        assertThat(platform.changeLog.records.stream()
                        .filter(r -> r.kind() == Kind.LAYER)
                        .count())
                .isEqualTo(history);
    }

    @Test
    void defaultsApiRemovesBothAdminLayersButKeepsPlayersOverrides() {
        registerLimit();
        writeLayers("4", "5");
        playerValue(6);
        var defaults = ControlCoreApi.get().defaults().actingFor(admin.id());

        assertThat(defaults.count(DefaultsApi.Section.MOD_SETTINGS, Optional.empty(), "homes:limit"))
                .isEqualTo(2);
        assertThat(defaults.restore(DefaultsApi.Section.MOD_SETTINGS, Optional.empty(), "")
                        .isSuccess())
                .isTrue();
        assertThat(platform.settingLayers.all()).doesNotContainKey(LIMIT);
        assertThat(settings.read(LIMIT, Optional.of(admin.id())).value().value())
                .isEqualTo("6");
    }

    @Test
    void aRefusedEndValuePutsTheOldWorldValueBackInTheWorldLayer() {
        registerLimit();
        writeLayers("4", "5");
        save("layers", "settings");
        writeLayers("7", "8");
        playerValue(10);
        ControlCoreApi.get()
                .settings()
                .require(
                        LIMIT,
                        value -> value.equals("5")
                                ? Result.failure(Error.validation("Homes.Rule", "World value refused"))
                                : Result.success())
                .value();

        assertThat(restore("layers")).contains("1 change(s), 1 failed", "homes:limit", "World value refused");
        assertLayers("4", "8");
        assertThat(settings.read(LIMIT, Optional.of(admin.id())).value().value())
                .isEqualTo("10");
    }

    @Test
    void aRuleThatWouldRejectAnIntermediateValueAcceptsAValidEndState() {
        registerLimit();
        writeLayers("4", "5");
        save("layers", "settings");
        writeLayers("7", "8");
        ControlCoreApi.get()
                .settings()
                .require(
                        LIMIT,
                        value -> value.equals("4")
                                        && !"5"
                                                .equals(settings.worldValues(LIMIT)
                                                        .get(UNKNOWN_WORLD))
                                ? Result.failure(Error.validation("Homes.Rule", "Restore the world first"))
                                : Result.success())
                .value();

        assertThat(restore("layers")).contains("2 change(s), 0 failed");
        assertLayers("4", "5");
    }

    @Test
    void storedValueThatNoLongerParsesIsReportedAndDoesNotReplaceTheLiveValue() {
        registerLimit();
        platform.settingLayers.put(LIMIT, SettingLayer.SERVER, null, "not-a-number");
        save("layers", "settings");
        settings.writeServerDefault(LIMIT, "7").value();

        assertThat(restore("layers")).contains("0 change(s), 1 failed");
        assertThat(platform.settingLayers.get(LIMIT, SettingLayer.SERVER, null)).contains("7");
    }

    @Test
    void aFailedLayerSaveIsReportedAndLeavesTheLiveValuesInPlace() {
        registerLimit();
        writeLayers("4", "5");
        save("layers", "settings");
        writeLayers("7", "8");
        platform.settingLayers.flushFails = true;

        assertThat(restore("layers")).contains("0 change(s), 2 failed", "save");
        assertLayers("7", "8");
    }

    @Test
    void anUnreadableLayerFileRefusesCaptureAndRestoreBeforeOtherSettingsChange() throws IOException {
        registerLimit();
        writeLayers("4", "5");
        save("good", "settings");
        SettingId welcome = SettingId.of("controlcore:welcome-message");
        settings.write(welcome, Optional.empty(), "Keep this").value();
        Path damaged = files.resolve("SettingLayers.json");
        Files.writeString(damaged, "{ broken");
        var disk = new JsonSettingLayers(damaged, platform.log);
        platform.settingLayers.problems = disk.problems();
        assertThat(disk.problems()).hasSize(1);

        assertThat(platform.commands
                        .run("cc-snapshot-save", admin, Map.of("name", "unsafe", "parts", "settings"))
                        .error()
                        .code())
                .isEqualTo("Snapshots.LayersUnreadable");
        assertThat(platform.commands
                        .run("cc-snapshot-restore", admin, Map.of("name", "good"))
                        .error()
                        .code())
                .isEqualTo("Snapshots.LayersUnreadable");
        assertThat(settings.read(welcome, Optional.empty()).value().value()).isEqualTo("Keep this");
        assertThat(platform.snapshots.find("unsafe")).isEmpty();
    }

    @Test
    void aRuleUndoThatFailsToSaveIsExplicitlyReported() {
        registerLimit();
        writeLayers("4", "5");
        save("layers", "settings");
        writeLayers("7", "8");
        ControlCoreApi.get()
                .settings()
                .require(LIMIT, value -> {
                    if (value.equals("5")) {
                        platform.settingLayers.flushFails = true;
                        return Result.failure(Error.validation("Homes.Rule", "World value refused"));
                    }
                    return Result.success();
                })
                .value();

        assertThat(restore("layers")).contains("1 failed", "homes:limit", "previous layer could not be saved");
        assertLayers("4", "5");
    }

    @Test
    void aMissingOrNoLongerLayeredSettingIsSkippedAndItsLiveDataIsUntouched() throws IOException {
        Files.writeString(files.resolve("missing.json"), """
                {"format":2,"parts":["settings"],"mods":["homes"],
                 "settingLayers":{"homes:missing":{"server":"4"},"homes:limit":{"world":{"not-loaded":"5"}}}}
                """);
        settings.register(SettingDefinition.player("homes", "limit", SettingType.integer(1, 10), 3))
                .value();
        platform.settingLayers.put(LIMIT, SettingLayer.WORLD, UNKNOWN_WORLD, "8");
        var disk = new JsonSnapshotStore(files, platform.log);
        platform.snapshots.save(disk.find("missing").orElseThrow()).value();

        assertThat(command(admin, "cc-snapshot-diff", Map.of("name", "missing")))
                .contains("2 saved value(s)");
        assertThat(restore("missing")).contains("0 change(s), 0 failed");
        assertThat(platform.settingLayers.get(LIMIT, SettingLayer.WORLD, UNKNOWN_WORLD))
                .contains("8");
        assertThat(platform.settingLayers.all()).doesNotContainKey(SettingId.of("homes:missing"));
    }

    @Test
    void aSecondAdminCanChangeALayerAfterPreviewAndTheRestoreStillUsesTheSavedValue() {
        registerLimit();
        var other = platform.players.join("OtherAdmin");
        writeLayers("4", "5");
        save("layers", "settings");
        command(admin, "cc-snapshot-diff", Map.of("name", "layers"));
        command(other, "cc-set-world", Map.of("id", LIMIT.toString(), "world", UNKNOWN_WORLD, "value", "8"));

        restore("layers");
        assertLayers("4", "5");
    }

    @Test
    void snapshotsAndEditPermissionDoNotLetANonAdminSeeOrRestoreAdminLayers() {
        registerLimit();
        writeLayers("4", "5");
        save("layers", "settings");
        var editor = platform.players.join("Editor");
        platform.deniedNodesFor.put(editor.id(), List.of("settings", "admin"));
        command(admin, "cc-perm", Map.of("target", LIMIT.toString(), "side", "both", "node", "everyone"));
        writeLayers("7", "8");

        assertThat(command(editor, "cc-snapshot-diff", Map.of("name", "layers")))
                .doesNotContain(UNKNOWN_WORLD, "7 -> 4");
        assertThat(command(editor, "cc-snapshot-restore", Map.of("name", "layers")))
                .contains("left out");
        assertLayers("7", "8");
    }

    @Test
    void aProfileRestoresEmptyTextAndRemovesAbsentTextAsDistinctValues() throws IOException {
        SettingId text = SettingId.of("homes:text");
        settings.register(SettingDefinition.player("homes", "text", SettingType.text(30), "usual")
                        .layered())
                .value();
        settings.writeWorld(text, UNKNOWN_WORLD, "").value();
        save("empty-text", "settings:homes");
        command(admin, "cc-profile-mark", Map.of("snapshot", "empty-text"));
        var disk = new JsonSnapshotStore(files, platform.log);
        disk.save(platform.snapshots.find("empty-text").orElseThrow()).value();
        platform.snapshots.save(disk.find("empty-text").orElseThrow()).value();
        settings.resetWorld(text, UNKNOWN_WORLD).value();
        settings.writeServerDefault(text, "").value();

        for (String output : List.of(
                command(admin, "cc-snapshot-diff", Map.of("name", "empty-text")),
                command(admin, "cc-profile-preview", Map.of("profile", "empty-text")))) {
            assertThat(output).contains("Not set -> (empty)", "(empty) -> Not set");
        }
        command(admin, "cc-profile", Map.of("profile", "empty-text"));
        assertThat(settings.serverDefault(text)).isEmpty();
        assertThat(settings.worldValues(text)).containsExactlyEntriesOf(Map.of(UNKNOWN_WORLD, ""));
    }

    @Test
    void aVanillaProfileRemovesLayeredServerAndWorldValuesButKeepsPlayerValues() {
        registerLimit();
        writeLayers("4", "5");
        playerValue(6);
        save("before-vanilla", "settings:homes");

        command(admin, "cc-profile", Map.of("profile", "@vanilla"));

        assertThat(platform.settingLayers.get(LIMIT, SettingLayer.SERVER, null)).isEmpty();
        assertThat(platform.settingLayers.get(LIMIT, SettingLayer.WORLD, UNKNOWN_WORLD))
                .isEmpty();
        assertThat(settings.read(LIMIT, Optional.of(admin.id())).value().value())
                .isEqualTo("6");

        assertThat(restore("before-vanilla")).contains("2 change(s), 0 failed");
        assertLayers("4", "5");
        assertThat(settings.read(LIMIT, Optional.of(admin.id())).value().value())
                .isEqualTo("6");
    }

    @Test
    void aSnapshotRestoresAnEmptyTextListAsAnOverride() {
        SettingId list = SettingId.of("homes:list");
        settings.register(SettingDefinition.player("homes", "list", SettingType.textList(5, 30), List.of("usual"))
                        .layered())
                .value();
        settings.writeServerDefault(list, "").value();
        save("list", "settings:homes");
        settings.resetServerDefault(list).value();

        restore("list");
        assertThat(settings.serverDefault(list)).contains("");
    }

    private void registerLimit() {
        settings.register(SettingDefinition.player("homes", "limit", SettingType.integer(1, 10), 3)
                        .layered())
                .value();
    }

    private void writeLayers(String server, String world) {
        settings.writeServerDefault(LIMIT, server).value();
        settings.writeWorld(LIMIT, UNKNOWN_WORLD, world).value();
    }

    private void assertLayers(String server, String world) {
        assertThat(platform.settingLayers.get(LIMIT, SettingLayer.SERVER, null)).contains(server);
        assertThat(platform.settingLayers.get(LIMIT, SettingLayer.WORLD, UNKNOWN_WORLD))
                .contains(world);
    }

    private void playerValue(int value) {
        settings.write(LIMIT, Optional.of(admin.id()), Integer.toString(value)).value();
    }

    private void save(String name, String parts) {
        command(admin, "cc-snapshot-save", Map.of("name", name, "parts", parts));
    }

    private String restore(String name) {
        return command(admin, "cc-snapshot-restore", Map.of("name", name));
    }

    private String command(PlayerInfo who, String name, Map<String, Object> args) {
        var reply = platform.commands.run(name, who, args);
        assertThat(reply.isSuccess()).as("%s: %s", name, reply).isTrue();
        return reply.value().text().orElse("");
    }
}
