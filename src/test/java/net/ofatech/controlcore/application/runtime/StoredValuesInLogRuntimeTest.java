package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.automation.ActionKind;
import net.ofatech.controlcore.domain.model.automation.AutomationView;
import net.ofatech.controlcore.domain.model.automation.Rule;
import net.ofatech.controlcore.domain.model.automation.Trigger;
import net.ofatech.controlcore.domain.model.keys.CustomKeyBind;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.infrastructure.persistence.DeathRuleRows;
import org.junit.jupiter.api.Test;

/** A value read from a file may hold a secret, so the log names the thing and never repeats the value. */
class StoredValuesInLogRuntimeTest extends RuntimeTestBase {

    private static final String SECRET = "s3cr3t";
    private static final String HISTORY_DAYS = "controlcore:history-days";

    private void startUp() {
        runtime.setup();
        runtime.start();
    }

    private void assertNotLogged() {
        assertThat(platform.log.lines)
                .noneMatch(line -> line.toLowerCase(java.util.Locale.ROOT).contains(SECRET));
    }

    private void assertLogged(String text) {
        assertThat(platform.log.lines).anyMatch(line -> line.contains(text));
        assertNotLogged();
    }

    @Test
    void aSettingThatNoLongerFits() {
        platform.settingStore.values.put(SettingId.of(HISTORY_DAYS), SECRET);
        startUp();

        run("cc-get", Map.of("id", HISTORY_DAYS));

        assertLogged(HISTORY_DAYS);
    }

    @Test
    void savedKeysThatCannotBeRead() {
        platform.keyBinds.values.put(SettingId.of("controlcore:open-preferences"), SECRET);
        platform.customKeyBinds.binds.put("warp", new CustomKeyBind("warp", SECRET, "warp spawn", false));
        startUp();

        run("cc-keys", Map.of());

        assertLogged("controlcore:open-preferences");
        assertLogged("warp");
    }

    @Test
    void aSavedDeathRuleThatCannotBeRead() {
        startUp();
        PlayerInfo bob = platform.players.join("Bob");
        platform.playerData.put(bob.id(), "players.death-rule", SECRET);

        platform.deaths.rules.outcome(bob.id(), "default", false);

        assertLogged(bob.id().toString());
    }

    @Test
    void aSavedServerDeathRuleThatCannotBeRead() {
        FakeSettingStore store = new FakeSettingStore();
        RecordingLog log = new RecordingLog();
        SettingId id = SettingId.of("controlcore:death-row");
        store.values.put(id, SECRET);

        new DeathRuleRows(store, log).entries(path -> id);

        assertThat(log.lines).isNotEmpty().noneMatch(line -> line.contains(SECRET));
    }

    @Test
    void aFrequencyFileThatCannotBeUnderstood() throws IOException {
        write(platform.frequencyFile, "{\"frequencies\":[{\"id\":\"x\",\"name\":\"n\",\"owner\":\"s3cr3t\"}]}");
        startUp();
        PlayerInfo bob = platform.players.join("Bob");

        net.ofatech.controlcore.api.ControlCoreApi.get().frequencies().all();
        run("cc-frequencies", Map.of());

        assertLogged("Could not understand");
    }

    @Test
    void aMaterialsFileThatCannotBeUnderstood() throws IOException {
        write(platform.materialFile, "{\"values\":{\"s3cr3t bad\":{\"x\":1}}}");
        startUp();

        run("cc-materials", Map.of());

        assertLogged("Could not understand");
    }

    @Test
    void aSnapshotValueThatCannotBeRestored() {
        startUp();
        platform.snapshots.snapshots.put(
                "old",
                new Snapshot(
                        "old",
                        Instant.EPOCH,
                        "",
                        Set.of(Snapshot.Part.SETTINGS),
                        Set.of("controlcore"),
                        null,
                        Map.of(HISTORY_DAYS, SECRET),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        false,
                        false));

        reply("cc-snapshot-restore", Map.of("name", "old"));

        assertLogged(HISTORY_DAYS);
    }

    @Test
    void anAutomationRuleValueThatDoesNotFit() {
        platform.automationRules.rules = List.of(new Rule(
                "bad",
                "Bad",
                true,
                Trigger.JOIN,
                "",
                List.of(),
                List.of(new Rule.Action(ActionKind.SET_SETTING, HISTORY_DAYS + "=" + SECRET)),
                0));
        startUp();
        PlayerInfo bob = platform.players.join("Bob");

        platform.connectedPublisher.publish(new PlayerJoined(bob));

        assertLogged("Automation rule Bad");
    }

    @Test
    void settingCommandsLogTheSettingAndNeverTheValue() {
        startUp();

        run("cc-set", Map.of("id", "server:server-name", "value", SECRET));
        assertLogged("server:server-name");
        platform.log.lines.clear();
        run("cc-reset", Map.of("id", "server:server-name"));

        assertLogged("server:server-name");
        assertThat(platform.log.lines).noneMatch(line -> line.contains("Hytale Server"));
    }

    @Test
    void aChangeFromOutsideIsLoggedWithoutTheValue() {
        startUp();
        platform.scheduler.runAll();

        platform.serverConfig.write("ServerName", SECRET);
        platform.scheduler.runAll();

        assertLogged("server:server-name changed outside ControlCore");
    }

    @Test
    void aSavedAutomationRuleIsLoggedWithoutItsValues() {
        startUp();
        run("open-admin-config", Map.of());

        platform.controlPanel
                .lastContent
                .automation()
                .orElseThrow()
                .save(
                        Optional.empty(),
                        new AutomationView.Form(
                                "Greeting",
                                "join",
                                "",
                                "none",
                                "",
                                List.of(new AutomationView.Step("message-all", SECRET)),
                                ""));

        assertThat(platform.automationRules.rules).hasSize(1);
        assertLogged("Greeting");
    }

    private void run(String command, Map<String, ?> args) {
        platform.commands.run(command, platform.players.join("Caller"), Map.copyOf(args));
    }

    private void reply(String command, Map<String, ?> args) {
        run(command, args);
    }

    private static void write(Path file, String data) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"saveVersion\":1,\"data\":" + data + "}");
    }
}
