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
import net.ofatech.controlcore.domain.model.settings.SettingRights;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.fakes.FakePlayerData;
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
        return new SettingsRegistry(new FakeSettingStore(), new FakePlayerData(), bus, bus, log, new ModNames());
    }

    private SettingRights rights(String json, SettingDefinition<?> definition) throws IOException {
        Path file = Files.writeString(directory.resolve("SettingPermissions.json"), json);
        var policy = new SettingPermissionPolicy(
                new JsonSettingPermissionStore(file, log), (player, node) -> false, registry(), ChangeRecorder.NONE);
        return policy.rights(Optional.of(new PlayerId(UUID.randomUUID())), definition);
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
