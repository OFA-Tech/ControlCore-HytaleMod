package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.Warps;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CC-116: the World tab's Warps part. */
class WarpsScreenRuntimeTest extends RuntimeTestBase {

    private static final String PAGE = "controlcore:world";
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

    private PlayerInfo ana;
    private PlayerInfo ben;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        platform.players.join("Admin");
        ana = normal("Ana");
        ben = normal("Ben");
        platform.warps.standing.put(ana.id(), new double[] {10, 64, -5});
        platform.warps.warps.put("arena", new Warps.Warp("arena", "default", 1, 2, 3, "Someone"));
        platform.warps.warps.put("market", new Warps.Warp("market", "default", 7, 8, 9, "Someone"));
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(
                player.id(),
                FakePlatform.andActionNodes(ADMIN_NODES).stream()
                        .filter(node -> !node.equals("players.teleport"))
                        .toList());
        return player;
    }

    private HubView open(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of("page", PAGE)).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    private static HubView.View click(PlayerInfo player, HubView hub, String elementId, String value) {
        HubView.View now = hub.current();
        HubView.View[] after = new HubView.View[1];
        ChangeContext.fromPanel(
                player.id(),
                player.name(),
                () -> after[0] = hub.click(now.pageId(), now.cardId(), elementId, Optional.ofNullable(value))
                        .orElseThrow());
        return after[0];
    }

    private static List<String> buttons(HubView hub) {
        return hub.current().elements().stream()
                .filter(HubElement.Buttons.class::isInstance)
                .flatMap(element -> ((HubElement.Buttons) element).buttons().stream())
                .map(HubButton::id)
                .toList();
    }

    /** The buttons inside the cards' details too. */
    private List<String> allButtons(PlayerInfo player, HubView hub, String card) {
        click(player, hub, card, null);
        return buttons(hub);
    }

    private boolean hasWorldTab(PlayerInfo player) {
        platform.commands.run("cc-hub", player, Map.of());
        return HubMenu.tabs(platform.controlPanel.lastRequest, platform.controlPanel.lastContent)
                .contains(ControlPanelTab.WORLD);
    }

    @Test
    void theWarpSearchBoxSaysSearchNotSave() {
        platform.commandPermissions.grantWarps(ana.id());
        assertThat(open(ana).current().elements())
                .filteredOn(e -> e.id().equals("warp-search"))
                .singleElement()
                .satisfies(e -> assertThat(((HubElement.Field) e).submitLabel().map(Text::fallback))
                        .contains("Search"));
    }

    @Test
    void aPlayerWithoutAnyWarpRightHasNoWorldTab() {
        assertThat(hasWorldTab(ana)).isFalse();
        assertThat(platform.commands.run("cc-hub", ana, Map.of("page", PAGE)).isSuccess())
                .isFalse();
    }

    @Test
    void aPlayerHytaleLetsUseAWarpCommandHasTheTab() {
        platform.commandPermissions.set(ana.id(), "warp go", true);
        assertThat(hasWorldTab(ana)).isTrue();
    }

    @Test
    void theTabIsGoneWhenHytaleCannotBeAskedOrThePluginIsOff() {
        platform.commandPermissions.grantWarps(ana.id());
        assertThat(hasWorldTab(ana)).isTrue();
        platform.commandPermissions.fails = true;
        assertThat(hasWorldTab(ana)).isFalse();
        platform.commandPermissions.fails = false;
        platform.warps.available = false;
        assertThat(hasWorldTab(ana)).isFalse();
    }

    @Test
    void eachButtonShowsOnlyWithItsOwnHytalePermission() {
        platform.commandPermissions.set(ana.id(), "warp list", true);
        HubView only = open(ana);
        assertThat(buttons(only)).doesNotContain("warp-set");
        assertThat(allButtons(ana, only, "warp:arena")).doesNotContain("go:arena", "remove:arena");

        platform.commandPermissions.set(ana.id(), "warp go", true);
        assertThat(allButtons(ana, open(ana), "warp:arena"))
                .contains("go:arena")
                .doesNotContain("remove:arena");

        platform.commandPermissions.set(ana.id(), "warp remove", true);
        platform.commandPermissions.set(ana.id(), "warp set", true);
        HubView all = open(ana);
        assertThat(buttons(all)).contains("warp-set");
        assertThat(allButtons(ana, all, "warp:arena")).contains("go:arena", "remove:arena");
    }

    @Test
    void aPlayerWithoutTheTeleportRightButWithHytalesWarpGoSeesGoAndGoes() {
        PlayerInfo cy = platform.players.join("Cy");
        platform.deniedNodesFor.put(cy.id(), FakePlatform.andActionNodes(ADMIN_NODES));
        platform.warps.standing.put(cy.id(), new double[] {0, 0, 0});
        platform.commandPermissions.set(cy.id(), "warp list", true);
        platform.commandPermissions.set(cy.id(), "warp go", true);
        HubView hub = open(cy);

        assertThat(allButtons(cy, hub, "warp:arena")).contains("go:arena");
        click(cy, hub, "go:arena", null);

        assertThat(platform.warps.moved).containsExactly(cy.id() + "->arena");
    }

    @Test
    void aPlayerWhoLosesEveryRightWhileTheTabIsOpenIsShutOutOfThePage() {
        platform.commandPermissions.grantWarps(ana.id());
        HubView hub = open(ana);
        assertThat(hub.current().pageId()).isEqualTo(PAGE);

        for (String command : List.of("warp list", "warp go", "warp set", "warp remove")) {
            platform.commandPermissions.set(ana.id(), command, false);
        }
        HubView.View now = hub.current();

        HubView.View after =
                hub.click(now.pageId(), "", "warp-search", Optional.of("mark")).orElseThrow();
        assertThat(after.pageId()).isEmpty();
        assertThat(after.notice()).isEqualTo("That is no longer available.");
        assertThat(hub.open(PAGE).closed()).isTrue();
    }

    @Test
    void goMovesThePlayer() {
        platform.commandPermissions.grantWarps(ana.id());
        HubView hub = open(ana);
        allButtons(ana, hub, "warp:arena");

        HubView.View after = click(ana, hub, "go:arena", null);

        assertThat(platform.warps.moved).containsExactly(ana.id() + "->arena");
        assertThat(after.notice()).isEqualTo("Going to the warp arena.");
    }

    @Test
    void aPermissionLostAfterTheDrawingRefusesThePress() {
        platform.commandPermissions.grantWarps(ana.id());
        HubView hub = open(ana);
        allButtons(ana, hub, "warp:arena");

        platform.commandPermissions.set(ana.id(), "warp go", false);
        click(ana, hub, "go:arena", null);

        assertThat(platform.warps.moved).isEmpty();
    }

    @Test
    void aPermissionThatCannotBeResolvedAfterTheDrawingRefusesThePress() {
        platform.commandPermissions.grantWarps(ana.id());
        HubView hub = open(ana);
        allButtons(ana, hub, "warp:arena");

        platform.commandPermissions.fails = true;
        click(ana, hub, "go:arena", null);
        click(ana, hub, "remove:arena", null);
        click(ana, hub, "remove:arena", null);

        assertThat(platform.warps.moved).isEmpty();
        assertThat(platform.warps.warps).containsKey("arena");
    }

    @Test
    void settingAFreeNameAsksNothingAndWritesHistoryFromThePanel() {
        platform.commandPermissions.grantWarps(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "warp-name", "Fort");
        assertThat(buttons(open(ana))).doesNotContain("warp-replace");
        HubView.View after = click(ana, hub, "warp-set", null);

        assertThat(platform.warps.warps).containsKey("fort");
        assertThat(after.notice()).isEqualTo("Set the warp Fort here.");
        ChangeRecord record = platform.changeLog.records.getLast();
        assertThat(record.source()).isEqualTo(ChangeRecord.Source.PANEL);
        assertThat(record.actor().player()).contains(ana.id());
    }

    @Test
    void replacingAskedFirstAndOnlyTheSecondPressOverwrites() {
        platform.commandPermissions.grantWarps(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "warp-name", "arena");

        assertThat(buttons(hub)).contains("warp-replace").doesNotContain("warp-set");
        HubView.View first = click(ana, hub, "warp-replace", null);

        assertThat(first.notice()).contains("Replace the warp arena with here");
        assertThat(platform.warps.warps.get("arena").creator()).isEqualTo("Someone");
        click(ana, hub, "warp-replace", null);
        assertThat(platform.warps.warps.get("arena").creator()).isEqualTo("Ana");
    }

    @Test
    void anEditedNameBetweenThePressesStartsTheAskingAgain() {
        platform.commandPermissions.grantWarps(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "warp-name", "arena");
        click(ana, hub, "warp-replace", null);
        click(ana, hub, "warp-name", "market");

        click(ana, hub, "warp-replace", null);

        assertThat(platform.warps.warps.get("market").creator()).isEqualTo("Someone");
    }

    @Test
    void removingAsksFirstAndAProtectedWarpStays() {
        platform.commandPermissions.grantWarps(ana.id());
        HubView hub = open(ana);
        allButtons(ana, hub, "warp:arena");

        click(ana, hub, "remove:arena", null);
        assertThat(platform.warps.warps).containsKey("arena");
        platform.warps.protectedBy.put("arena", Optional.of("Part of the arena"));
        HubView.View refused = click(ana, hub, "remove:arena", null);

        assertThat(platform.warps.warps).containsKey("arena");
        assertThat(refused.notice()).contains("Part of the arena");
        platform.warps.protectedBy.clear();
        click(ana, hub, "remove:arena", null);
        click(ana, hub, "remove:arena", null);
        assertThat(platform.warps.warps).doesNotContainKey("arena");
    }

    @Test
    void aSearchNarrowsTheList() {
        platform.commandPermissions.grantWarps(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "warp-search", "mark");

        assertThat(hub.current().elements().stream()
                        .filter(HubElement.CardGrid.class::isInstance)
                        .flatMap(grid -> ((HubElement.CardGrid) grid).cards().stream())
                        .map(card -> card.title().fallback()))
                .containsExactly("market");
    }
}
