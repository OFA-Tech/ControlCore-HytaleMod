package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubApi;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.HubPageClosed;
import net.ofatech.controlcore.domain.event.HubPageOpened;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubRuntimeTest extends RuntimeTestBase {

    private static final String START = "controlcore:panel-start-tab";

    private final List<DomainEvent> events = new ArrayList<>();
    private PlayerInfo admin;
    private PlayerInfo guest;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(
                guest.id(),
                net.ofatech.controlcore.fakes.FakePlatform.andActionNodes(List.of(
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
                        "snapshots")));
        ControlCoreApi.get().events().subscribe(HubPageOpened.class, events::add);
        ControlCoreApi.get().events().subscribe(HubPageClosed.class, events::add);
    }

    @Test
    void aPlayerWithoutRightsGetsTheHubWithoutAdminPages() {
        var result = platform.commands.run("cc-hub", guest, Map.of());

        assertThat(result.isSuccess()).isTrue();
        assertThat(HubMenu.tabs(platform.controlPanel.lastRequest, platform.controlPanel.lastContent))
                .containsExactly(
                        ControlPanelTab.HOME,
                        ControlPanelTab.LAND,
                        ControlPanelTab.PEOPLE,
                        ControlPanelTab.PLAYER_PREFS,
                        ControlPanelTab.KEYMAPS,
                        ControlPanelTab.MODS,
                        ControlPanelTab.MOD_HUB,
                        ControlPanelTab.MATERIALS);
    }

    @Test
    void aHiddenPageAndAPageThatDoesNotExistGiveTheSameError() {
        var hidden = platform.commands.run("cc-hub", guest, Map.of("page", "controlcore:health"));
        var missing = platform.commands.run("cc-hub", guest, Map.of("page", "controlcore:nothing"));

        assertThat(hidden.error().code()).isEqualTo("Hub.UnknownPage");
        assertThat(missing.error().code()).isEqualTo("Hub.UnknownPage");
        assertThat(platform.controlPanel.opened).isEmpty();
        assertThat(platform.commands
                        .run("cc-hub", admin, Map.of("page", "controlcore:health"))
                        .isSuccess())
                .isTrue();
        assertThat(shown()).isEqualTo(ControlPanelTab.HEALTH);
    }

    @Test
    void theOldCommandsOpenTheirOwnPage() {
        platform.commands.run(COMMAND, admin, Map.of());
        assertThat(shown()).isEqualTo(ControlPanelTab.SERVER_CONFIGS);

        platform.commands.run("prefs", admin, Map.of());
        assertThat(shown()).isEqualTo(ControlPanelTab.PLAYER_PREFS);
        assertThat(platform.controlPanel.lastRequest).isEqualTo(ControlPanelRequest.PLAYER_PREFERENCES);
    }

    @Test
    void aStartPageSavedBeforeStillWorks() {
        startOn("Keymaps");

        platform.commands.run("cc-hub", admin, Map.of());

        assertThat(shown()).isEqualTo(ControlPanelTab.KEYMAPS);
    }

    @Test
    void lastPageUsedOpensThatPageUntilThePlayerMayNoLongerSeeIt() {
        startOn("Last page used");
        platform.commands.run("cc-hub", admin, Map.of());
        platform.controlPanel.choose(admin.id(), ControlPanelTab.HEALTH);
        platform.controlPanel.dismiss(admin.id());

        platform.commands.run("cc-hub", admin, Map.of());
        assertThat(shown()).isEqualTo(ControlPanelTab.HEALTH);

        platform.deniedNodesFor.put(admin.id(), platform.deniedNodesFor.get(guest.id()));
        platform.commands.run("cc-hub", admin, Map.of());
        assertThat(shown()).isEqualTo(ControlPanelTab.HOME);
    }

    @Test
    void openingChangingAndClosingAPageEachSendOneEvent() {
        HubApi hub = ControlCoreApi.get().hub();

        assertThat(hub.open(admin.id(), "controlcore:mods").isSuccess()).isTrue();
        assertThat(hub.openPage(admin.id())).contains("controlcore:mods");
        platform.controlPanel.choose(admin.id(), ControlPanelTab.MODS);
        platform.controlPanel.choose(admin.id(), ControlPanelTab.HISTORY);
        assertThat(hub.close(admin.id()).isSuccess()).isTrue();

        assertThat(hub.openPage(admin.id())).isEmpty();
        assertThat(events)
                .containsExactly(
                        new HubPageOpened(admin.id(), "controlcore:mods"),
                        new HubPageClosed(admin.id(), "controlcore:mods"),
                        new HubPageOpened(admin.id(), "controlcore:history"),
                        new HubPageClosed(admin.id(), "controlcore:history"));
    }

    @Test
    void aReplacedPanelThatClosesLateDoesNotCloseTheNewOne() {
        HubApi hub = ControlCoreApi.get().hub();
        hub.open(admin.id(), "controlcore:mods");
        var replaced = platform.controlPanel.listener(admin.id());
        hub.open(admin.id(), "controlcore:health");

        replaced.closed();

        assertThat(hub.openPage(admin.id())).contains("controlcore:health");
        assertThat(events)
                .containsExactly(
                        new HubPageOpened(admin.id(), "controlcore:mods"),
                        new HubPageClosed(admin.id(), "controlcore:mods"),
                        new HubPageOpened(admin.id(), "controlcore:health"));
    }

    @Test
    void refreshAndCloseNeedAnOpenPanel() {
        HubApi hub = ControlCoreApi.get().hub();

        assertThat(hub.refresh(guest.id()).error().code()).isEqualTo("Hub.NotOpen");
        assertThat(hub.close(guest.id()).error().code()).isEqualTo("Hub.NotOpen");

        platform.commands.run("cc-hub", guest, Map.of());
        assertThat(hub.refresh(guest.id()).isSuccess()).isTrue();
        assertThat(platform.controlPanel.refreshed).containsExactly(guest.id());
    }

    private ControlPanelTab shown() {
        return platform.controlPanel.lastTab;
    }

    private void startOn(String page) {
        assertThat(platform.commands
                        .run("cc-pref", admin, Map.of("id", START, "value", page))
                        .isSuccess())
                .isTrue();
    }
}
