package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** History names the player who acted through {@code hub().actingFor(player)}. */
class HubHistoryActorRuntimeTest extends RuntimeTestBase {

    private static final List<String> ADMIN_NODES = List.of(
            "admin",
            "settings",
            "announcements",
            "backups",
            "bans",
            "players",
            "restart",
            "maintenance",
            "history",
            "history.rollback",
            "snapshots");
    private static final String CLAN = "vampires:clan";

    private PlayerInfo admin;
    private PlayerInfo guest;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(guest.id(), FakePlatform.andActionNodes(ADMIN_NODES));
        for (PlayerInfo player : List.of(admin, guest)) {
            platform.connectedPublisher.publish(new PlayerJoined(player));
        }
    }

    @Test
    void aHubPageChangeNamesTheAdminWhoMadeIt() {
        var pages = ControlCoreApi.get().hub().pages();
        pages.register("vampires", 0, HubPage.of(CLAN, Text.of("Clan"), who -> List.of()));
        int before = platform.changeLog.records.size();

        assertThat(ControlCoreApi.get()
                        .hub()
                        .actingFor(admin.id())
                        .pages()
                        .setEnabled(CLAN, false)
                        .isSuccess())
                .isTrue();

        assertThat(platform.changeLog.records).hasSizeGreaterThan(before);
        ChangeRecord record = platform.changeLog.records.getLast();
        assertThat(record.target()).containsIgnoringCase("vampires");
        assertThat(record.newValue()).isEqualTo("false");
        assertThat(record.actor().player()).contains(admin.id());
        assertThat(record.actor().name()).isEqualTo("Admin");
        assertThat(record.source()).isEqualTo(ChangeRecord.Source.API);
    }

    @Test
    void aShortcutChangeNamesTheAdminWhoMadeIt() {
        int before = platform.changeLog.records.size();

        assertThat(ControlCoreApi.get()
                        .hub()
                        .actingFor(admin.id())
                        .shortcuts()
                        .add(new Shortcut("Spawn", "spawn", false))
                        .isSuccess())
                .isTrue();

        assertThat(platform.changeLog.records).hasSize(before + 1);
        ChangeRecord record = platform.changeLog.records.getLast();
        assertThat(record.kind()).isEqualTo(ChangeRecord.Kind.SHORTCUT);
        assertThat(record.target()).isEqualTo("Spawn");
        assertThat(record.actor().player()).contains(admin.id());
        assertThat(record.actor().name()).isEqualTo("Admin");
        assertThat(record.source()).isEqualTo(ChangeRecord.Source.API);
    }

    @Test
    void aRefusedShortcutChangeWritesNoHistory() {
        int before = platform.changeLog.records.size();

        assertThat(ControlCoreApi.get()
                        .hub()
                        .actingFor(guest.id())
                        .shortcuts()
                        .add(new Shortcut("Spawn", "spawn", false))
                        .isFailure())
                .isTrue();

        assertThat(platform.changeLog.records).hasSize(before);
    }

    @Test
    void aRefusedHubPageChangeWritesNoHistory() {
        var pages = ControlCoreApi.get().hub().pages();
        pages.register("vampires", 0, HubPage.of(CLAN, Text.of("Clan"), who -> List.of()));
        int before = platform.changeLog.records.size();

        assertThat(ControlCoreApi.get()
                        .hub()
                        .actingFor(guest.id())
                        .pages()
                        .setEnabled(CLAN, false)
                        .isFailure())
                .isTrue();

        assertThat(platform.changeLog.records).hasSize(before);
    }
}
