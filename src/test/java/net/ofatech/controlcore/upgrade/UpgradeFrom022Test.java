package net.ofatech.controlcore.upgrade;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.runtime.ModRuntime;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.keys.CustomKeyBind;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Starts this version on the files the released 0.22.2 wrote (src/test/resources/upgrade022/data, produced by running
 * the 0.22.2 stores, with the values read back there in expected/) and asserts that every value survives.
 */
class UpgradeFrom022Test {

    static final Path FIXTURES = Path.of("src/test/resources/upgrade022");
    static final Path AFTER = Path.of("build/upgrade-after");
    static final List<String> PLAYERS =
            List.of("Admin", "Alice", "Bob", "Çelik", "Dora", "Eve", "Finn", "Gus", "Hal", "Ivy", "Jo");

    @TempDir
    Path work;

    Path data;
    Map<String, byte[]> original;

    static final class Run {
        final DiskPlatform disk;
        final ModRuntime runtime;

        Run(Path dir) throws IOException {
            disk = new DiskPlatform(dir);
            giveWorldAndBackups(disk, dir.getParent());
            runtime = new ModRuntime(disk, UpgradeFrom022Test.class.getClassLoader());
            runtime.setup();
            runtime.start();
            registerWhatTheMod022Registered(ControlCoreApi.get());
            for (String name : PLAYERS) {
                disk.fake.players.join(name);
            }
        }

        void stop() {
            runtime.shutdown();
        }
    }

    private Run start() throws IOException {
        return new Run(data);
    }

    /** A planned restore runs at start and replaces the world: it has its own test. */
    private void copyFixtures() throws IOException {
        data = work.resolve("data");
        copyTree(FIXTURES.resolve("data"), data);
        Files.delete(data.resolve("PendingRestore.json"));
        deleteTree(data.resolve("pending-restore"));
        original = bytesOf(data);
    }

    private static void giveWorldAndBackups(DiskPlatform disk, Path root) throws IOException {
        Path universe = root.resolve("universe");
        if (!Files.exists(universe)) {
            copyTree(FIXTURES.resolve("outside-universe"), universe);
        }
        Path backups = root.resolve("backups");
        if (!Files.exists(backups)) {
            copyTree(FIXTURES.resolve("outside-backups"), backups);
        }
        disk.fake.backups.universe = universe;
        disk.fake.backups.directory = Optional.of(backups);
    }

    static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> walk = Files.walk(from)) {
            for (Path source : walk.toList()) {
                Path target = to.resolve(from.relativize(source).toString());
                if (Files.isDirectory(source)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(source, target);
                }
            }
        }
    }

    static Map<String, byte[]> bytesOf(Path root) throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(root.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
            }
        }
        return files;
    }

    static String expected(String name) throws IOException {
        return Files.readString(FIXTURES.resolve("expected").resolve(name), StandardCharsets.UTF_8);
    }

    /** What a mod does on every start: it registers its settings and key actions again. */
    static void registerWhatTheMod022Registered(ControlCoreApi api) {
        var settings = api.settings();
        var mod = "upgmod";
        settings.setModName(mod, "Upgrade Mod ü");
        settings.register(SettingDefinition.server(mod, "count", SettingType.integer(-50, 50), 3));
        settings.register(SettingDefinition.server(mod, "ratio", SettingType.decimal(0, 1), 0.5));
        settings.register(SettingDefinition.server(mod, "on", SettingType.bool(), false));
        settings.register(SettingDefinition.server(mod, "note", SettingType.text(4000), "abc"));
        settings.register(SettingDefinition.server(mod, "empty-text", SettingType.text(10), "abc"));
        settings.register(SettingDefinition.server(mod, "tint", SettingType.color(), "#ffffff"));
        settings.register(SettingDefinition.server(mod, "mode", SettingType.choice("one", "two", "three"), "one"));
        settings.register(SettingDefinition.server(mod, "names", SettingType.textList(5, 20), List.of("a", "b")));
        settings.register(SettingDefinition.server(mod, "no-names", SettingType.textList(5, 20), List.of("a", "b")));
        settings.register(SettingDefinition.player(mod, "pcount", SettingType.integer(0, 9), 1));
        settings.register(SettingDefinition.player(mod, "pnote", SettingType.text(300), ""));
        settings.register(SettingDefinition.player(mod, "pflag", SettingType.bool(), true));
        settings.register(SettingDefinition.server("latemod", "level", SettingType.integer(0, 100), 1));
        for (String name : List.of("warp", "home", "spawn")) {
            api.keymaps()
                    .register(
                            KeyAction.of(mod, name).displayName("Ação " + name).command("say " + name));
        }
    }

    private static String effective(ControlCoreApi api) {
        StringBuilder out = new StringBuilder();
        for (var row : api.settings().snapshot(SettingScope.SERVER, Optional.empty())) {
            out.append(row.id())
                    .append(" = ")
                    .append(row.value())
                    .append(" overridden=")
                    .append(row.overridden())
                    .append('\n');
        }
        for (String name : PLAYERS) {
            var id = PlayerId.of(UUID.nameUUIDFromBytes(name.getBytes()));
            for (var row : api.settings().snapshot(SettingScope.PLAYER, Optional.of(id))) {
                out.append(row.id())
                        .append('@')
                        .append(id.value())
                        .append(" = ")
                        .append(row.value())
                        .append(" overridden=")
                        .append(row.overridden())
                        .append('\n');
            }
        }
        return out.toString();
    }

    private static List<String> lines(String text) {
        return Arrays.stream(text.split("\n")).filter(line -> !line.isBlank()).toList();
    }

    private void assertNothingMovedAsideOrLost() throws IOException {
        Map<String, byte[]> now = bytesOf(data);
        assertThat(now.keySet())
                .as("no file was moved aside, copied as edited, or left half written")
                .noneMatch(name -> name.contains(".broken-") || name.contains(".edited-") || name.endsWith(".tmp"));
        assertThat(now.keySet()).as("no file of 0.22.2 is gone").containsAll(original.keySet());
    }

    private static List<String> problemLines(DiskPlatform disk) {
        return disk.fake.log.lines.stream()
                .filter(line -> line.startsWith("WARN") || line.startsWith("ERROR"))
                // 0.22.2 refuses that name too (KeymapRegistry.customId); the entry must stay in the file.
                .filter(line -> !line.startsWith("WARN Ignoring custom key bind '"))
                .toList();
    }

    private void assertEveryValueIsThere(Run run) throws IOException {
        DiskPlatform disk = run.disk;
        ControlCoreApi api = ControlCoreApi.get();

        assertThat(disk.problems()).as("own files with a problem").isEmpty();

        assertThat(Canon.of(disk.settings.all()))
                .as("SettingValues.json")
                .isEqualTo(expected("SettingValues.json.txt"));
        assertThat(Canon.of(disk.worldSettings.all()))
                .as("WorldSettings.json")
                .isEqualTo(expected("WorldSettings.json.txt"));
        assertThat(Canon.of(disk.permissions.all()))
                .as("SettingPermissions.json")
                .isEqualTo(expected("SettingPermissions.json.txt"));
        assertThat(Canon.of(disk.customBinds.all()))
                .as("CustomKeyBinds.json")
                .isEqualTo(expected("CustomKeyBinds.json.txt"));
        // 0.22.2 has no order field and a save numbers the rules by position, so only the list order is compared.
        String rulesCanon = Canon.of(disk.rules.all()).replaceAll(", order=\\d+", "");
        assertThat(rulesCanon).as("AutomationRules.json").isEqualTo(expected("AutomationRules.json.txt"));
        assertThat(Canon.of(disk.announcements.load()))
                .as("Announcements.json")
                .isEqualTo(expected("Announcements.json.txt"));
        assertThat(Canon.of(disk.maintenance.load()))
                .as("Maintenance.json")
                .isEqualTo(expected("Maintenance.json.txt"));
        assertThat(Canon.of(disk.activeProfile.get()))
                .as("ActiveProfile.json")
                .isEqualTo(expected("ActiveProfile.json.txt"));
        // 0.22.2's snapshots have no imported mark; strip it as for the rules' order above.
        assertThat(Canon.of(disk.snapshots.all()).replace(", imported=false", ""))
                .as("snapshots/")
                .isEqualTo(expected("snapshots.txt"));

        StringBuilder keys = new StringBuilder();
        for (String id : List.of("upgmod:warp", "upgmod:home", "upgmod:spawn")) {
            keys.append(id).append(" keys=").append(disk.keyBinds.get(SettingId.of(id)));
            keys.append(" action=")
                    .append(disk.gameActions.get(SettingId.of(id)))
                    .append('\n');
        }
        assertThat(keys.toString())
                .as("KeyBinds.json + KeyGameActions.json")
                .isEqualTo(expected("KeyBinds+KeyGameActions.txt"));

        String players = expected("players.json.txt");
        assertThat(Canon.of(disk.playerData.all())).as("players.json").isEqualTo(players);

        String historyExpected = expected("history.txt");
        List<ChangeRecord> history = disk.history.since(Instant.EPOCH);
        List<String> kept = history.stream()
                .map(Canon::of)
                .filter(historyExpected::contains)
                .toList();
        assertThat("[" + String.join(", ", kept) + "]")
                .as("history/ (records of 0.22.2)")
                .isEqualTo(historyExpected);
        assertThat(history).as("an old record has no mod entry").allMatch(record -> record.id() > 0);
        history.stream()
                .filter(record -> historyExpected.contains(Canon.of(record)))
                .forEach(record ->
                        assertThat(record.mod()).as("record " + record.id()).isEmpty());

        // Settings.json is read by Hytale's own config and holds one switch.
        assertThat(disk.settingsProvider.current().controlPanelEnabled())
                .as("Settings.json ControlPanelEnabled")
                .isFalse();

        List<String> now = lines(effective(api));
        List<String> before = lines(expected("SettingsEffective.txt"));
        List<String> changed = before.stream()
                .filter(line -> line.contains("overridden=true"))
                .filter(line -> !now.contains(line))
                .toList();
        assertThat(changed)
                .as("settings an admin or player had set, as the API shows them now")
                .isEmpty();
    }

    @Test
    void everyValueOfEveryFile022WroteIsThereAfterStart() throws IOException {
        copyFixtures();
        Run run = start();
        try {
            assertEveryValueIsThere(run);
            assertThat(problemLines(run.disk))
                    .as("log of the start: warnings and errors")
                    .isEmpty();
        } finally {
            run.stop();
        }
        assertNothingMovedAsideOrLost();
    }

    @Test
    void startAloneChangesNoByteOfAnyFile() throws IOException {
        copyFixtures();
        Run run = start();
        run.stop();
        Map<String, byte[]> now = bytesOf(data);
        List<String> different = original.entrySet().stream()
                .filter(entry -> !Arrays.equals(entry.getValue(), now.get(entry.getKey())))
                .map(Map.Entry::getKey)
                .toList();
        assertThat(different)
                .as("files of 0.22.2 that start and stop rewrote: "
                        + different.stream()
                                .map(name -> name + "\nBEFORE " + new String(original.get(name), StandardCharsets.UTF_8)
                                        + "\nAFTER  " + new String(now.get(name), StandardCharsets.UTF_8))
                                .collect(Collectors.joining("\n")))
                .isEmpty();
        assertThat(now.keySet()).as("files start added").containsExactlyInAnyOrderElementsOf(original.keySet());
    }

    @Test
    void settingsThatChangedTheirDefaultOrWentAway() throws IOException {
        copyFixtures();
        Run run = start();
        try {
            List<String> now = lines(effective(ControlCoreApi.get()));
            List<String> differs = lines(expected("SettingsEffective.txt")).stream()
                    .filter(line -> !now.contains(line))
                    .toList();
            // Known: the start tab nobody chose is Home now, not Server Configs (a default, not a saved value).
            differs = differs.stream()
                    .filter(line ->
                            !(line.startsWith("controlcore:panel-start-tab@") && line.contains("overridden=false")))
                    .toList();
            assertThat(differs)
                    .as("rows of 0.22.2 that read otherwise now, set or not; now: "
                            + differs.stream()
                                    .map(line -> line.substring(0, line.indexOf(" = ")))
                                    .flatMap(key -> now.stream().filter(row -> row.startsWith(key + " = ")))
                                    .toList())
                    .isEmpty();
        } finally {
            run.stop();
        }
    }

    @Test
    void theNextSaveOfEveryFileKeepsEverything() throws IOException {
        copyFixtures();
        Run run = start();
        ControlCoreApi api = ControlCoreApi.get();
        DiskPlatform disk = run.disk;
        try {
            PlayerId admin = PlayerId.of(UUID.nameUUIDFromBytes("Admin".getBytes()));
            disk.playerData.put(admin, "tmp", "v");
            assertThat(disk.playerData.flush()).isTrue();
            disk.playerData.remove(admin, "tmp");
            assertThat(disk.playerData.flush()).isTrue();

            assertThat(api.settings()
                            .write(SettingId.of("controlcore:restart-countdown"), Optional.empty(), "30")
                            .isSuccess())
                    .isTrue();
            assertThat(api.settings()
                            .write(SettingId.of("controlcore:restart-countdown"), Optional.empty(), "600")
                            .isSuccess())
                    .isTrue();
            disk.settings.flush();

            disk.permissions
                    .all()
                    .forEach((target, rule) ->
                            assertThat(disk.permissions.put(target, rule)).isTrue());
            assertThat(disk.permissions.put("setting:upgmod:tmp", SettingPermission.of("a.b")))
                    .isTrue();
            assertThat(disk.permissions.put("setting:upgmod:tmp", SettingPermission.INHERIT))
                    .isTrue();

            disk.customBinds
                    .all()
                    .forEach(bind -> assertThat(disk.customBinds.put(bind)).isTrue());
            assertThat(disk.customBinds.put(new CustomKeyBind("tmp", "f12", "say tmp", false)))
                    .isTrue();
            assertThat(disk.customBinds.remove("tmp")).isTrue();
            assertThat(disk.rules.saveAll(disk.rules.all())).isTrue();
            assertThat(disk.announcements.save(disk.announcements.load())).isTrue();
            assertThat(disk.maintenance.save(disk.maintenance.load())).isTrue();
            disk.activeProfile.set(disk.activeProfile.get());
            for (String id : List.of("upgmod:warp", "upgmod:home", "upgmod:spawn")) {
                disk.keyBinds.get(SettingId.of(id)).ifPresent(keys -> disk.keyBinds.put(SettingId.of(id), keys));
                disk.gameActions.get(SettingId.of(id)).ifPresent(mode -> disk.gameActions.put(SettingId.of(id), mode));
            }
            disk.keyBinds.flush();
            disk.gameActions.flush();
            disk.snapshots
                    .all()
                    .forEach(
                            snapshot -> assertThat(disk.snapshots.save(snapshot).isSuccess())
                                    .isTrue());
            disk.history.append(new ChangeRecord(
                    999_999,
                    Instant.parse("2026-10-18T12:00:00Z"),
                    ChangeRecord.Actor.MOD,
                    ChangeRecord.Source.API,
                    ChangeRecord.Kind.SETTING,
                    "upgmod:tmp",
                    "a",
                    "b",
                    false,
                    0));
            disk.flush();
        } finally {
            run.stop();
        }
        assertNothingMovedAsideOrLost();
        assertThat(problemLines(disk))
                .as("log of the start and the saves: warnings and errors")
                .isEmpty();

        Run second = start();
        try {
            // The history of the first start also holds the record the test added; players.json may too.
            assertThat(second.disk.history.since(Instant.EPOCH)).anyMatch(record -> record.id() == 999_999);
            second.disk.history.deleteBefore(Instant.EPOCH);
            assertEveryValueIsThere(second);
            assertThat(problemLines(second.disk)).as("log of the second start").isEmpty();
        } finally {
            second.stop();
        }
        assertNothingMovedAsideOrLost();
        Files.createDirectories(AFTER.getParent());
        deleteTree(AFTER);
        copyTree(data, AFTER);
    }

    static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path path : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    @Test
    void aPlannedRestoreOf022IsStillPlannedOrDoneWithTheOldWorldKept() throws IOException {
        copyFixtures();
        Path backups = work.resolve("backups");
        Path universe = work.resolve("universe");
        copyTree(FIXTURES.resolve("outside-backups"), backups);
        copyTree(FIXTURES.resolve("outside-universe"), universe);
        DiskPlatform disk = new DiskPlatform(data);
        disk.fake.backups.universe = universe;
        disk.fake.backups.directory = Optional.of(backups);
        String before = Canon.of(disk.pendingRestore.load());
        ModRuntime runtime = new ModRuntime(disk, UpgradeFrom022Test.class.getClassLoader());
        runtime.setup();
        runtime.start();
        runtime.shutdown();

        List<String> names = Files.list(work)
                .map(path -> path.getFileName().toString())
                .sorted()
                .toList();
        String where = names + " stops=" + disk.fake.control.stops.size() + " log=" + problemLines(disk) + " pending="
                + Files.exists(data.resolve("PendingRestore.json"));
        boolean stillPending = Files.exists(data.resolve("PendingRestore.json"));
        boolean oldWorldKept = Files.exists(universe.resolve("worlds/default/old.txt"))
                || names.stream().anyMatch(name -> name.startsWith("universe-before-restore"));
        assertThat(stillPending || oldWorldKept).as(where).isTrue();
        assertThat(backups.resolve("2026-01-01_10-00-00.zip")).as(where).exists();
    }
}
