package net.ofatech.controlcore.application.hub;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.hub.MenuEntry;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.Test;

class HubMenuTest {

    @Test
    void homeComesFirstThenAdminPagesThenTheModHubThenPinnedPages() {
        List<MenuEntry> builtIn = List.of(
                HubMenu.entry(ControlPanelTab.SERVER_CONFIGS, 0),
                HubMenu.entry(ControlPanelTab.MODS, 0),
                HubMenu.entry(ControlPanelTab.HOME, 0),
                HubMenu.entry(ControlPanelTab.PLAYERS, 0),
                HubMenu.entry(ControlPanelTab.MOD_HUB, 0));
        List<MenuEntry> pinned = List.of(pinned("tech:power", 5), pinned("helix:b", 1), pinned("helix:a", 1));

        assertThat(HubMenu.entries(builtIn, pinned))
                .extracting(MenuEntry::id)
                .containsExactly(
                        "controlcore:home",
                        "controlcore:server-configs",
                        "controlcore:players",
                        "controlcore:mods",
                        "controlcore:mod-hub",
                        "helix:a",
                        "helix:b",
                        "tech:power");
    }

    @Test
    void theBadgeIsEmptyAtZeroAndStopsAtNinetyNine() {
        assertThat(HubMenu.entry(ControlPanelTab.MODS, 0).badge()).isEmpty();
        assertThat(HubMenu.entry(ControlPanelTab.MODS, 7).badge()).isEqualTo("7");
        assertThat(HubMenu.entry(ControlPanelTab.MODS, 99).badge()).isEqualTo("99");
        assertThat(HubMenu.entry(ControlPanelTab.MODS, 120).badge()).isEqualTo("99+");
    }

    @Test
    void theTabsAddedForTheHubHaveLabelsAndTheOldOnesKeepTheirs() {
        assertThat(ControlPanelTab.labels())
                .containsExactly(
                        "Server Configs",
                        "Mod Settings",
                        "Player Prefs",
                        "Keymaps",
                        "Mods",
                        "Permissions",
                        "History",
                        "Health",
                        "Automation",
                        "Home",
                        "Players",
                        "Mod Hub");
    }

    private static MenuEntry pinned(String id, int order) {
        return new MenuEntry(id, Text.of(id), "", order, 0);
    }

    @Test
    void everyBuiltInPageHasItsIcon() {
        assertThat(ControlPanelTab.values())
                .allSatisfy(tab -> assertThat(java.nio.file.Path.of(
                                "src/main/resources/Common/UI/Custom",
                                HubMenu.entry(tab, 0).icon()))
                        .exists());
    }
}
