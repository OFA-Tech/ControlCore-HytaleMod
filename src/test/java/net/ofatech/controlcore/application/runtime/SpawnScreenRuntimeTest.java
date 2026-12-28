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
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CC-117: the World tab's Spawn part. */
class SpawnScreenRuntimeTest extends RuntimeTestBase {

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

    private PlayerInfo admin;
    private PlayerInfo ana;
    private PlayerInfo ben;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        ana = normal("Ana");
        ben = normal("Ben");
        for (PlayerInfo player : List.of(ana, ben, admin)) {
            platform.spawns.standing.put(player.id(), new double[] {10, 64, -5});
            platform.spawns.inWorld.put(player.id(), "default");
            platform.tuning.worlds.put(player.id(), "default");
        }
        platform.spawns.spawns.put("default", new Spawns.Spawn("default", 1, 1, 2, 3));
        platform.spawns.spawns.put("nether", new Spawns.Spawn("nether", 1, 100, 50, 100));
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

    private static HubElement.Dropdown dropdown(HubView hub, String id) {
        return hub.current().elements().stream()
                .filter(HubElement.Dropdown.class::isInstance)
                .map(HubElement.Dropdown.class::cast)
                .filter(element -> element.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    private static boolean hasDropdown(HubView hub, String id) {
        return hub.current().elements().stream()
                .anyMatch(element -> element instanceof HubElement.Dropdown d && d.id().equals(id));
    }

    private boolean hasWorldTab(PlayerInfo player) {
        platform.commands.run("cc-hub", player, Map.of());
        return HubMenu.tabs(platform.controlPanel.lastRequest, platform.controlPanel.lastContent)
                .contains(ControlPanelTab.WORLD);
    }

    @Test
    void aPlayerWithoutAnySpawnRightHasNoWorldTab() {
        assertThat(hasWorldTab(ana)).isFalse();
        assertThat(platform.commands.run("cc-hub", ana, Map.of("page", PAGE)).isSuccess())
                .isFalse();
    }

    @Test
    void aPlayerHytaleLetsUseJustTheSpawnCommandHasTheTab() {
        platform.commandPermissions.set(ana.id(), "spawn", true);
        assertThat(hasWorldTab(ana)).isTrue();
    }

    @Test
    void theTabIsGoneWhenHytaleCannotBeAskedOrThePluginIsOff() {
        platform.commandPermissions.grantSpawn(ana.id());
        assertThat(hasWorldTab(ana)).isTrue();
        platform.commandPermissions.fails = true;
        assertThat(hasWorldTab(ana)).isFalse();
        platform.commandPermissions.fails = false;
        platform.spawns.available = false;
        assertThat(hasWorldTab(ana)).isFalse();
    }

    @Test
    void eachButtonShowsOnlyWithItsOwnHytalePermission() {
        platform.commandPermissions.set(ana.id(), "spawn", true);
        assertThat(buttons(open(ana))).containsExactly("spawn-go");

        platform.commandPermissions.set(ana.id(), "spawn set", true);
        assertThat(buttons(open(ana))).containsExactly("spawn-go", "spawn-set");

        platform.commandPermissions.set(ana.id(), "spawn set default", true);
        assertThat(buttons(open(ana))).containsExactly("spawn-go", "spawn-set", "spawn-reset");

        platform.commandPermissions.set(ana.id(), "spawn <1>", true);
        assertThat(buttons(open(ana))).containsExactly("spawn-go", "spawn-send", "spawn-set", "spawn-reset");
    }

    @Test
    void aButtonWhosePermissionCannotBeFoundIsHidden() {
        platform.commandPermissions.set(ana.id(), "spawn", true);
        platform.commandPermissions.set(ana.id(), "spawn set", true);
        assertThat(buttons(open(ana))).containsExactly("spawn-go", "spawn-set");
        assertThat(hasDropdown(open(ana), "spawn-player")).isFalse();
    }

    @Test
    void aPlayerWhoLosesEveryRightWhileTheTabIsOpenIsShutOutOfThePage() {
        platform.commandPermissions.grantSpawn(ana.id());
        HubView hub = open(ana);
        for (String command : List.of("spawn", "spawn <1>", "spawn set", "spawn set default")) {
            platform.commandPermissions.set(ana.id(), command, false);
        }
        HubView.View now = hub.current();

        HubView.View after = hub.click(now.pageId(), "", "spawn-world", Optional.of("nether"))
                .orElseThrow();

        assertThat(after.pageId()).isEmpty();
        assertThat(after.notice()).isEqualTo("That is no longer available.");
    }

    @Test
    void thePlayersOwnWorldIsFirstAndShowsWhereItsSpawnIs() {
        platform.commandPermissions.grantSpawn(ana.id());
        platform.tuning.worlds.put(ana.id(), "nether");
        HubView hub = open(ana);

        HubElement.Dropdown worlds = dropdown(hub, "spawn-world");

        assertThat(worlds.options().keySet()).containsExactly("nether", "default");
        assertThat(worlds.value()).isEqualTo("nether");
        assertThat(hub.current().elements())
                .anyMatch(element -> element instanceof HubElement.Fact fact
                        && fact.id().equals("spawn-where")
                        && fact.value().fallback().equals("100, 50, 100"));
    }

    @Test
    void goMovesThePlayerToTheChosenWorldsSpawn() {
        platform.commandPermissions.grantSpawn(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "spawn-world", "nether");
        HubView.View after = click(ana, hub, "spawn-go", null);

        assertThat(platform.spawns.moved).containsExactly(ana.id() + "->nether");
        assertThat(after.notice()).isEqualTo("Going to the spawn of nether.");
    }

    @Test
    void aPermissionLostAfterTheDrawingRefusesThePress() {
        platform.commandPermissions.grantSpawn(ana.id());
        HubView hub = open(ana);

        platform.commandPermissions.set(ana.id(), "spawn", false);
        click(ana, hub, "spawn-go", null);

        assertThat(platform.spawns.moved).isEmpty();
    }

    @Test
    void aPermissionThatCannotBeResolvedAfterTheDrawingRefusesEveryPress() {
        platform.commandPermissions.grantSpawn(ana.id());
        HubView hub = open(ana);

        platform.commandPermissions.fails = true;
        click(ana, hub, "spawn-go", null);
        click(ana, hub, "spawn-set", null);
        click(ana, hub, "spawn-set", null);
        click(ana, hub, "spawn-reset", null);
        click(ana, hub, "spawn-reset", null);

        assertThat(platform.spawns.moved).isEmpty();
        assertThat(platform.spawns.markedChanged).isEmpty();
        assertThat(platform.spawns.spawns.get("default").x()).isEqualTo(1);
    }

    @Test
    void setHereAsksFirstAndOnlyTheSecondPressChangesTheSpawnAndWritesHistoryFromThePanel() {
        platform.commandPermissions.grantSpawn(ana.id());
        HubView hub = open(ana);

        HubView.View first = click(ana, hub, "spawn-set", null);
        assertThat(first.notice()).contains("Set the spawn of default here");
        assertThat(platform.spawns.spawns.get("default").x()).isEqualTo(1);
        HubView.View second = click(ana, hub, "spawn-set", null);

        assertThat(platform.spawns.spawns.get("default").x()).isEqualTo(10);
        assertThat(platform.spawns.markedChanged).containsExactly("default");
        assertThat(second.notice()).isEqualTo("The spawn of default is now here.");
        ChangeRecord record = platform.changeLog.records.getLast();
        assertThat(record.kind()).isEqualTo(ChangeRecord.Kind.SPAWN);
        assertThat(record.source()).isEqualTo(ChangeRecord.Source.PANEL);
        assertThat(record.actor().player()).contains(ana.id());
    }

    @Test
    void setHereAlwaysSetsTheWorldThePlayerIsInWhateverIsPicked() {
        platform.commandPermissions.grantSpawn(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "spawn-world", "nether");
        click(ana, hub, "spawn-set", null);
        click(ana, hub, "spawn-set", null);

        assertThat(platform.spawns.spawns.get("default").x()).isEqualTo(10);
        assertThat(platform.spawns.spawns.get("nether").x()).isEqualTo(100);
    }

    @Test
    void backToDefaultAsksFirstAndOnlyTheSecondPressClearsThePickedWorld() {
        platform.commandPermissions.grantSpawn(ana.id());
        platform.spawns.defaults.put("nether", new Spawns.Spawn("nether", 1, 0, 70, 0));
        HubView hub = open(ana);
        click(ana, hub, "spawn-world", "nether");

        HubView.View first = click(ana, hub, "spawn-reset", null);
        assertThat(first.notice()).contains("Back to default");
        assertThat(platform.spawns.markedChanged).isEmpty();
        HubView.View second = click(ana, hub, "spawn-reset", null);

        assertThat(platform.spawns.spawns.get("nether").x()).isEqualTo(0);
        assertThat(platform.spawns.markedChanged).containsExactly("nether");
        assertThat(second.notice()).isEqualTo("The spawn of nether is back to the default.");
        assertThat(platform.changeLog.records.getLast().source()).isEqualTo(ChangeRecord.Source.PANEL);
    }

    @Test
    void theSetQuestionNamesTheWorldThePlayerIsInNotTheOnePicked() {
        platform.commandPermissions.grantSpawn(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "spawn-world", "nether");
        HubView.View first = click(ana, hub, "spawn-set", null);

        assertThat(first.notice()).contains("Set the spawn of default here");
    }

    @Test
    void sendingWithoutTheRightToGoYourselfOffersNoButton() {
        platform.commandPermissions.set(ana.id(), "spawn <1>", true);

        HubView hub = open(ana);

        assertThat(buttons(hub)).isEmpty();
        assertThat(hasDropdown(hub, "spawn-player")).isFalse();
    }

    @Test
    void aPlayerWithOnlyWarpRightsSeesNoSpawnPart() {
        platform.commandPermissions.set(ana.id(), "warp go", true);

        HubView hub = open(ana);

        assertThat(hub.current().elements())
                .noneMatch(element -> element instanceof HubElement.Heading heading
                        && heading.id().equals("spawn"));
        assertThat(hasDropdown(hub, "spawn-world")).isFalse();
    }

    @Test
    void aPlayerWithoutTheTeleportRightGoesButHasNoSendButtonOrList() {
        PlayerInfo cy = platform.players.join("Cy");
        platform.deniedNodesFor.put(cy.id(), FakePlatform.andActionNodes(ADMIN_NODES));
        platform.spawns.standing.put(cy.id(), new double[] {0, 0, 0});
        platform.spawns.inWorld.put(cy.id(), "default");
        platform.tuning.worlds.put(cy.id(), "default");
        platform.commandPermissions.grantSpawn(cy.id());
        HubView hub = open(cy);

        assertThat(buttons(hub)).contains("spawn-go").doesNotContain("spawn-send");
        assertThat(hasDropdown(hub, "spawn-player")).isFalse();
        click(cy, hub, "spawn-go", null);

        assertThat(platform.spawns.moved).containsExactly(cy.id() + "->default");
    }

    @Test
    void changingTheWorldBetweenThePressesStartsTheAskingAgain() {
        platform.commandPermissions.grantSpawn(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "spawn-reset", null);
        click(ana, hub, "spawn-world", "nether");

        click(ana, hub, "spawn-reset", null);

        assertThat(platform.spawns.markedChanged).isEmpty();
    }

    @Test
    void theSendListHoldsOnlyPlayersThePressWouldNotBeRefusedFor() {
        platform.commandPermissions.grantSpawn(ana.id());
        HubView hub = open(ana);

        assertThat(dropdown(hub, "spawn-player").options().values())
                .extracting(text -> text.fallback())
                .containsExactly("Ben");
    }

    @Test
    void theSendListLeavesOutAPlayerTheGameHidesFromTheSender() {
        platform.commandPermissions.grantSpawn(ana.id());
        platform.players.hidden.put(ana.id(), ben.id());

        assertThat(
                        hasDropdown(open(ana), "spawn-player")
                                ? dropdown(open(ana), "spawn-player").options().values().stream()
                                        .map(text -> text.fallback())
                                        .toList()
                                : List.<String>of())
                .doesNotContain("Ben");
    }

    @Test
    void sendingAPickedPlayerMovesThemAndSaysWho() {
        platform.commandPermissions.grantSpawn(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "spawn-player", ben.id().toString());
        HubView.View after = click(ana, hub, "spawn-send", null);

        assertThat(platform.spawns.moved).containsExactly(ben.id() + "->default");
        assertThat(after.notice()).isEqualTo("Sent Ben to the spawn of default.");
    }

    @Test
    void sendingWithNobodyPickedAsksToPickSomebody() {
        platform.commandPermissions.grantSpawn(ana.id());
        platform.players.leave(ben);
        HubView hub = open(ana);

        HubView.View after = click(ana, hub, "spawn-send", null);

        assertThat(platform.spawns.moved).isEmpty();
        assertThat(after.notice()).isEqualTo("Pick a player first.");
    }
}
