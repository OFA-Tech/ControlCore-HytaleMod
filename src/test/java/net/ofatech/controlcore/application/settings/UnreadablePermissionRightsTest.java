package net.ofatech.controlcore.application.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.model.settings.SettingRights;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.config.SettingPermissionStore;
import net.ofatech.controlcore.fakes.FakePlayerContext;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.FakePlayers;
import net.ofatech.controlcore.fakes.FakeSettingLayers;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.infrastructure.persistence.JsonSettingPermissionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A rule that cannot be read must never open a setting wider than the admin meant. */
class UnreadablePermissionRightsTest {

    @TempDir
    private Path directory;

    private final RecordingLog log = new RecordingLog();

    private final SettingDefinition<?> preference = SettingDefinition.player("homes", "motd", SettingType.bool(), true);

    private final SettingDefinition<?> server = SettingDefinition.server("homes", "motd", SettingType.bool(), true);

    private SettingsRegistry registry() {
        DomainEventBus bus = new DomainEventBus(log);
        return new SettingsRegistry(
                new FakeSettingStore(),
                new FakePlayerData(),
                bus,
                bus,
                log,
                new ModNames(),
                new FakePlayerContext(),
                new FakePlayers(),
                new FakeSettingLayers());
    }

    private SettingRights rights(String json, SettingDefinition<?> definition) throws IOException {
        Path file = Files.writeString(directory.resolve("SettingPermissions.json"), json);
        var policy = new SettingPermissionPolicy(
                new JsonSettingPermissionStore(file, log), (player, node) -> false, registry(), ChangeRecorder.NONE);
        return policy.rights(Optional.of(new PlayerId(UUID.randomUUID())), definition);
    }

    private SettingPermissionPolicy policy(SettingPermissionStore store) {
        return new SettingPermissionPolicy(
                store, (player, node) -> node.endsWith("moderator"), registry(), ChangeRecorder.NONE);
    }

    private void assertLocked(Path file) {
        var store = new JsonSettingPermissionStore(file, log);
        var policy = policy(store);
        var player = Optional.of(new PlayerId(UUID.randomUUID()));
        assertThat(store.unreadable()).isTrue();
        assertThat(policy.rights(player, preference)).isEqualTo(SettingRights.NONE);
        assertThat(policy.rights(player, server)).isEqualTo(SettingRights.NONE);
        assertThat(policy.rights(Optional.empty(), preference)).isEqualTo(SettingRights.EDIT);
        assertThat(store.put("setting:homes:motd", SettingPermission.of("everyone")))
                .isFalse();
        assertThat(log.lines).anyMatch(line -> line.contains("only admins"));
    }

    @Test
    void aFileThatCannotBeReadLocksSettingsAndIsLeftWhereItIs() throws IOException {
        for (String json : new String[] {"{ broken", "", "  \n", "null", "[]"}) {
            Path file = Files.writeString(directory.resolve("SettingPermissions.json"), json);
            log.lines.clear();

            assertLocked(file);
            // As after a restart: still locked, because the file was not moved or written over.
            assertLocked(file);
            assertThat(file).hasContent(json);
        }
    }

    @Test
    void aFileThatCannotBeOpenedLocksSettings() throws IOException {
        assertLocked(Files.createDirectory(directory.resolve("SettingPermissions.json")));
    }

    @Test
    void aRepairedFileOpensSettingsAgain() throws IOException {
        Path file = Files.writeString(directory.resolve("SettingPermissions.json"), "{ broken");
        assertLocked(file);
        Files.writeString(file, "{}");

        var store = new JsonSettingPermissionStore(file, log);

        assertThat(store.unreadable()).isFalse();
        assertThat(policy(store).rights(Optional.of(new PlayerId(UUID.randomUUID())), preference))
                .isEqualTo(SettingRights.EDIT);
    }

    @Test
    void noFileAtAllLocksNothing() {
        var store = new JsonSettingPermissionStore(directory.resolve("SettingPermissions.json"), log);

        assertThat(store.unreadable()).isFalse();
    }

    @Test
    void anUnreadableViewAlsoClosesEditing() throws IOException {
        for (String rule : new String[] {"{\"view\": {\"x\": 1}}", "{\"view\": {\"x\": 1}, \"edit\": \"everyone\"}"}) {
            String json = "{\"setting:homes:motd\": " + rule + "}";
            assertThat(rights(json, preference)).as(rule).isEqualTo(SettingRights.NONE);
            assertThat(rights(json, server)).as(rule).isEqualTo(SettingRights.NONE);
        }
    }

    @Test
    void anUnreadableEditKeepsAReadableView() throws IOException {
        String json = "{\"setting:homes:motd\": {\"view\": \"everyone\", \"edit\": {\"x\": 1}}}";

        assertThat(rights(json, preference)).isEqualTo(SettingRights.VIEW);
        assertThat(rights(json, server)).isEqualTo(SettingRights.VIEW);
    }

    @Test
    void anUnreadableRuleIsNotReplacedByAnotherSpellingOfItsName() throws IOException {
        String open = "{\"view\": \"everyone\", \"edit\": \"everyone\"}";
        for (String json : new String[] {
            "{\"Setting:Homes:Motd\": 7, \"setting:homes:motd\": " + open + "}",
            "{\"setting:homes:motd\": " + open + ", \"Setting:Homes:Motd\": 7}"
        }) {
            log.lines.clear();

            assertThat(rights(json, preference)).as(json).isEqualTo(SettingRights.NONE);

            assertThat(log.lines)
                    .anyMatch(line -> line.contains("Setting:Homes:Motd") && line.contains("setting:homes:motd"));
        }
    }
}
