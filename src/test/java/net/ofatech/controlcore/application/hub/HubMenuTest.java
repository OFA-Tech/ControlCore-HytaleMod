package net.ofatech.controlcore.application.hub;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.hub.MenuEntry;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.Test;

class HubMenuTest {

    @Test
    void yourPagesComeFirstThenTheModsWithPinnedPagesThenTheServer() {
        List<MenuEntry> builtIn = List.of(
                HubMenu.entry(ControlPanelTab.SERVER_CONFIGS, 0),
                HubMenu.entry(ControlPanelTab.MODS, 0),
                HubMenu.entry(ControlPanelTab.KEYMAPS, 0),
                HubMenu.entry(ControlPanelTab.HOME, 0),
                HubMenu.entry(ControlPanelTab.PLAYERS, 0),
                HubMenu.entry(ControlPanelTab.MOD_HUB, 0));
        List<MenuEntry> menu =
                HubMenu.entries(builtIn, List.of(pinned("tech:power", 5), pinned("helix:b", 1), pinned("helix:a", 1)));

        assertThat(menu)
                .extracting(MenuEntry::id)
                .containsExactly(
                        "controlcore:home",
                        "controlcore:keymaps",
                        "controlcore:mods",
                        "controlcore:mod-hub",
                        "helix:a",
                        "helix:b",
                        "tech:power",
                        "controlcore:server-configs",
                        "controlcore:players");
        assertThat(headings(menu)).containsExactly("You", "", "Mods", "", "", "", "", "Server", "");
    }

    @Test
    void aGroupWithNothingToSeeHasNoHeading() {
        List<MenuEntry> menu = HubMenu.entries(
                List.of(HubMenu.entry(ControlPanelTab.HOME, 0), HubMenu.entry(ControlPanelTab.MOD_HUB, 0)), List.of());

        assertThat(headings(menu)).containsExactly("You", "Mods");
    }

    @Test
    void everyAdminPageIsInTheServerGroup() {
        assertThat(List.of(
                        ControlPanelTab.SERVER_CONFIGS,
                        ControlPanelTab.PLAYERS,
                        ControlPanelTab.MOD_SETTINGS,
                        ControlPanelTab.PERMISSIONS,
                        ControlPanelTab.HISTORY,
                        ControlPanelTab.HEALTH,
                        ControlPanelTab.AUTOMATION))
                .allSatisfy(tab ->
                        assertThat(headings(List.of(HubMenu.entry(tab, 0)))).containsExactly("Server"));
    }

    @Test
    void materialsIsInTheModsGroupBecauseEveryoneHasIt() {
        assertThat(headings(List.of(HubMenu.entry(ControlPanelTab.MATERIALS, 0))))
                .containsExactly("Mods");
    }

    private static List<String> headings(List<MenuEntry> menu) {
        return IntStream.range(0, menu.size())
                .mapToObj(index ->
                        HubMenu.heading(menu, index).map(Text::fallbackText).orElse(""))
                .toList();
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
                        "Mod Hub",
                        "Materials",
                        "Land",
                        "People");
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
