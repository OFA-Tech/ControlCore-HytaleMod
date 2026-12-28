package net.ofatech.controlcore.upgrade;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.application.runtime.ModRuntime;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.automation.Rule;
import net.ofatech.controlcore.domain.model.automation.Trigger;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Reads files written by the save code at the v0.29.0 tag (src/test/resources/upgrade029, values read back there in
 * expected/), then saves and reads again. The names and ids in them are made up.
 */
class UpgradeFrom029Test {

    private static final Path FIXTURES = Path.of("src/test/resources/upgrade029");
    private static final List<String> ACTIONS = List.of(
            "upgmod:warp", "upgmod:home", "upgmod:spawn", "controlcore:open-preferences", "controlcore:toggle-hud");

    @TempDir
    Path work;

    private Path data;

    @BeforeEach
    void copyTheOldFiles() throws IOException {
        data = work.resolve("data");
        UpgradeFrom022Test.copyTree(FIXTURES.resolve("data"), data);
    }

    private static String expected(String name) throws IOException {
        return Files.readString(FIXTURES.resolve("expected").resolve(name), StandardCharsets.UTF_8);
    }

    private static void startAndStop(DiskPlatform disk) {
        ModRuntime runtime = new ModRuntime(disk, UpgradeFrom029Test.class.getClassLoader());
        runtime.setup();
        runtime.start();
        runtime.shutdown();
        disk.flush();
    }

    private static void assertReads(DiskPlatform disk) throws IOException {
        assertThat(Canon.of(disk.playerData.all())).as("players.json").isEqualTo(expected("players.json.txt"));
        StringBuilder keys = new StringBuilder();
        for (String id : ACTIONS) {
            keys.append(id).append(" keys=").append(disk.keyBinds.get(SettingId.of(id)));
            keys.append(" action=")
                    .append(disk.gameActions.get(SettingId.of(id)))
                    .append('\n');
        }
        assertThat(keys.toString())
                .as("KeyBinds.json + KeyGameActions.json")
                .isEqualTo(expected("KeyBinds+KeyGameActions.txt"));
        assertThat(Canon.of(disk.activeProfile.get()))
                .as("ActiveProfile.json")
                .isEqualTo(expected("ActiveProfile.json.txt"));
        assertThat(Canon.of(disk.worldSettings.all()))
                .as("WorldSettings.json")
                .isEqualTo(expected("WorldSettings.json.txt"));
        assertThat(Canon.of(disk.rules.all()))
                .as("AutomationRules.json + AutomationEventRules.json")
                .isEqualTo(expected("AutomationRules.json.txt"));
        assertThat(disk.problems()).as("files with a problem").isEmpty();
    }

    /** Changes every file and changes it back, so each one is written again in full. */
    private static void saveEveryFile(DiskPlatform disk) {
        PlayerId someone = PlayerId.of(UUID.nameUUIDFromBytes("Admin".getBytes(StandardCharsets.UTF_8)));
        disk.playerData.put(someone, "tmp", "v");
        assertThat(disk.playerData.flush()).isTrue();
        disk.playerData.remove(someone, "tmp");
        assertThat(disk.playerData.flush()).isTrue();

        SettingId tmp = SettingId.of("upgmod:tmp");
        disk.keyBinds.put(tmp, "f1");
        disk.gameActions.put(
                tmp, disk.gameActions.get(SettingId.of("upgmod:home")).orElseThrow());
        disk.worldSettings.put(tmp, "1");
        disk.flush();
        disk.worldSettings.flush();
        disk.keyBinds.remove(tmp);
        disk.gameActions.remove(tmp);
        disk.worldSettings.remove(tmp);
        disk.flush();
        disk.worldSettings.flush();

        Optional<String> profile = disk.activeProfile.get();
        disk.activeProfile.set(Optional.of("tmp"));
        disk.activeProfile.set(profile);

        List<Rule> rules = disk.rules.all();
        List<Rule> more = new ArrayList<>(rules);
        for (Trigger trigger : List.of(Trigger.JOIN, Trigger.PLAYER_DIES)) {
            more.add(new Rule(
                    "tmp-" + trigger.id(), "tmp " + trigger.id(), false, trigger, "", List.of(), List.of(), 0, 0L));
        }
        assertThat(disk.rules.saveAll(more)).isTrue();
        assertThat(disk.rules.saveAll(rules)).isTrue();
    }

    @Test
    void whatTheLastReleaseSavedIsReadAndKeptByTheNextSave() throws IOException {
        Files.delete(data.resolve("PendingRestore.json"));
        DiskPlatform disk = new DiskPlatform(data);
        startAndStop(disk);
        assertReads(disk);

        saveEveryFile(disk);

        DiskPlatform again = new DiskPlatform(data);
        startAndStop(again);
        assertReads(again);
    }

    @Test
    void aPlannedRestoreIsReadAndKeptByTheNextSave() throws IOException {
        DiskPlatform disk = new DiskPlatform(data);
        var plan = disk.pendingRestore.load();
        assertThat(Canon.of(plan)).isEqualTo(expected("PendingRestore.json.txt"));

        assertThat(disk.pendingRestore.save(plan.orElseThrow())).isTrue();

        assertThat(Canon.of(new DiskPlatform(data).pendingRestore.load()))
                .isEqualTo(expected("PendingRestore.json.txt"));
    }

    @Test
    void aPlannedRestoreOfTheLastReleaseIsCarriedOutAtStart() throws IOException {
        Path universe = work.resolve("universe");
        Files.createDirectories(universe.resolve("worlds/default"));
        Files.writeString(universe.resolve("worlds/default/new.txt"), "new");
        DiskPlatform disk = new DiskPlatform(data);
        disk.fake.backups.universe = universe;
        disk.fake.backups.directory = Optional.of(work.resolve("backups"));
        Instant planned = disk.pendingRestore.load().orElseThrow().at();
        disk.fake.clock.now = planned.plus(Duration.ofHours(1));

        startAndStop(disk);

        assertThat(universe.resolve("worlds/default/config.json")).exists();
        assertThat(universe.resolve("worlds/default/new.txt")).doesNotExist();
        assertThat(data.resolve("PendingRestore.json")).doesNotExist();
    }
}
