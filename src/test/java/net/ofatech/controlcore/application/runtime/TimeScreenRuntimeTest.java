package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CC-118: the World tab's Time part. */
class TimeScreenRuntimeTest extends RuntimeTestBase {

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

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
        platform.deniedNodesFor.put(ana.id(), FakePlatform.andActionNodes(ADMIN_NODES));
        platform.tuning.worlds.put(ana.id(), "default");
        platform.times.world("default", 14 * 60 + 30, 3, false);
        platform.times.world("nether", 6 * 60, 9, true);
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

    private static List<HubButton> allButtons(HubView hub) {
        return hub.current().elements().stream()
                .filter(HubElement.Buttons.class::isInstance)
                .flatMap(element -> ((HubElement.Buttons) element).buttons().stream())
                .toList();
    }

    private static List<String> timeButtons(HubView hub) {
        return allButtons(hub).stream()
                .map(HubButton::id)
                .filter(id -> id.startsWith("time-"))
                .toList();
    }

    private static HubButton button(HubView hub, String id) {
        return allButtons(hub).stream()
                .filter(button -> button.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    private static HubElement.Dropdown dropdown(HubView hub, String id) {
        return hub.current().elements().stream()
                .filter(HubElement.Dropdown.class::isInstance)
                .map(HubElement.Dropdown.class::cast)
                .filter(element -> element.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    private static Optional<HubElement.Fact> fact(HubView hub, String id) {
        return hub.current().elements().stream()
                .filter(element ->
                        element instanceof HubElement.Fact fact && fact.id().equals(id))
                .map(HubElement.Fact.class::cast)
                .findFirst();
    }

    private boolean hasWorldTab(PlayerInfo player) {
        platform.commands.run("cc-hub", player, Map.of());
        return HubMenu.tabs(platform.controlPanel.lastRequest, platform.controlPanel.lastContent)
                .contains(ControlPanelTab.WORLD);
    }

    private ChangeRecord last() {
        return platform.changeLog.records.getLast();
    }

    @Test
    void aPlayerWithoutAnyTimeRightHasNoTimePartAndNoTab() {
        assertThat(hasWorldTab(ana)).isFalse();
        assertThat(platform.commands.run("cc-hub", ana, Map.of("page", PAGE)).isSuccess())
                .isFalse();
    }

    @Test
    void aPlayerHytaleLetsUseJustTheTimePauseCommandHasTheTabWithOnlyThePauseButton() {
        platform.commandPermissions.set(ana.id(), "time pause", true);
        assertThat(hasWorldTab(ana)).isTrue();
        assertThat(timeButtons(open(ana))).containsExactly("time-pause");
    }

    @Test
    void eachButtonShowsOnlyWithItsOwnHytalePermission() {
        platform.commandPermissions.set(ana.id(), "time <1>", true);
        assertThat(timeButtons(open(ana))).containsExactly("time-set");

        platform.commandPermissions.set(ana.id(), "time dusk", true);
        assertThat(timeButtons(open(ana))).containsExactly("time-set", "time-dusk");

        platform.commandPermissions.grantTime(ana.id());
        assertThat(timeButtons(open(ana)))
                .containsExactly("time-set", "time-dawn", "time-midday", "time-dusk", "time-midnight", "time-pause");
    }

    @Test
    void aButtonWhosePermissionCannotBeFoundIsHiddenAndSoIsTheTab() {
        platform.commandPermissions.grantTime(ana.id());
        platform.commandPermissions.fails = true;
        assertThat(hasWorldTab(ana)).isFalse();
    }

    @Test
    void aPlayerWithOnlyWarpRightsSeesNoTimePart() {
        platform.commandPermissions.set(ana.id(), "warp go", true);
        HubView hub = open(ana);
        assertThat(hub.current().elements())
                .noneMatch(element -> element instanceof HubElement.Heading heading
                        && heading.id().equals("time"));
        assertThat(timeButtons(hub)).isEmpty();
    }

    @Test
    void thePlayersOwnWorldIsFirstAndShowsItsTimeDayAndPause() {
        platform.commandPermissions.grantTime(ana.id());
        platform.tuning.worlds.put(ana.id(), "nether");
        HubView hub = open(ana);

        HubElement.Dropdown worlds = dropdown(hub, "time-world");

        assertThat(worlds.options().keySet()).containsExactly("nether", "default");
        assertThat(worlds.value()).isEqualTo("nether");
        assertThat(fact(hub, "time-now").orElseThrow().value().fallback()).isEqualTo("06:00, day 9, paused");
        click(ana, hub, "time-world", "default");
        assertThat(fact(hub, "time-now").orElseThrow().value().fallback()).isEqualTo("14:30, day 3");
    }

    @Test
    void theHourFieldAndSetTimeChangeTheChosenWorldAndWriteHistoryFromThePanel() {
        platform.commandPermissions.grantTime(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "time-hour", "18.5");
        HubView.View after = click(ana, hub, "time-set", null);

        assertThat(platform.times.read("default").orElseThrow().at()).isEqualTo("18:30");
        assertThat(after.notice()).isEqualTo("Changed the time of default.");
        assertThat(last().kind()).isEqualTo(ChangeRecord.Kind.TIME);
        assertThat(last().source()).isEqualTo(ChangeRecord.Source.PANEL);
        assertThat(last().actor().player()).contains(ana.id());
        assertThat(last().oldValue()).isEqualTo("14:30|3|");
        assertThat(last().newValue()).isEqualTo("18:30|3|");
    }

    @Test
    void aCommaWorksAsTheDecimalMark() {
        platform.commandPermissions.grantTime(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "time-hour", "18,5");
        click(ana, hub, "time-set", null);

        assertThat(platform.times.read("default").orElseThrow().at()).isEqualTo("18:30");
    }

    @Test
    void anHourThatIsNotANumberOrOutOfRangeChangesNothingAndSays() {
        platform.commandPermissions.grantTime(ana.id());
        HubView hub = open(ana);

        for (String bad : List.of("", "soon", "25", "-1", "NaN")) {
            click(ana, hub, "time-hour", bad);
            HubView.View after = click(ana, hub, "time-set", null);
            assertThat(after.notice()).as(bad).isEqualTo("The hour is a number from 0 to 24, such as 6.5.");
        }
        assertThat(platform.times.written).isEmpty();
    }

    @Test
    void theNamedTimeButtonsSetTheirTimeInTheChosenWorld() {
        platform.commandPermissions.grantTime(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "time-world", "nether");
        click(ana, hub, "time-midday", null);

        assertThat(platform.times.read("nether").orElseThrow().at()).isEqualTo("12:00");
        assertThat(platform.times.read("default").orElseThrow().at()).isEqualTo("14:30");
    }

    @Test
    void pauseBecomesResumeAndBackAndEachPressIsInHistory() {
        platform.commandPermissions.grantTime(ana.id());
        HubView hub = open(ana);

        HubView.View paused = click(ana, hub, "time-pause", null);
        assertThat(platform.times.read("default").orElseThrow().paused()).isTrue();
        assertThat(paused.notice()).isEqualTo("Paused the time of default.");
        assertThat(button(hub, "time-pause").label().fallback()).isEqualTo("Resume");

        HubView.View resumed = click(ana, hub, "time-pause", null);
        assertThat(platform.times.read("default").orElseThrow().paused()).isFalse();
        assertThat(resumed.notice()).isEqualTo("Resumed the time of default.");
        assertThat(button(hub, "time-pause").label().fallback()).isEqualTo("Pause");
        assertThat(last().kind()).isEqualTo(ChangeRecord.Kind.TIME);
    }

    @Test
    void aPermissionLostAfterTheDrawingRefusesThePress() {
        platform.commandPermissions.grantTime(ana.id());
        HubView hub = open(ana);

        platform.commandPermissions.set(ana.id(), "time <1>", false);
        platform.commandPermissions.set(ana.id(), "time midday", false);
        platform.commandPermissions.set(ana.id(), "time pause", false);
        click(ana, hub, "time-set", null);
        click(ana, hub, "time-midday", null);
        click(ana, hub, "time-pause", null);

        assertThat(platform.times.written).isEmpty();
    }

    @Test
    void aPermissionThatCannotBeResolvedAfterTheDrawingRefusesEveryPress() {
        platform.commandPermissions.grantTime(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "time-hour", "12");
        platform.commandPermissions.fails = true;
        click(ana, hub, "time-set", null);
        click(ana, hub, "time-dawn", null);
        click(ana, hub, "time-pause", null);

        assertThat(platform.times.written).isEmpty();
    }

    @Test
    void aWorldWhoseTimeAModKeepsNamesTheModGreysTheButtonsAndRefusesThePresses() {
        platform.modCatalog.add("acme:moons", false);
        ControlCoreApi.get().world().keepsTime("acme:moons", "default");
        platform.commandPermissions.grantTime(ana.id());
        HubView hub = open(ana);

        assertThat(hub.current().elements())
                .anyMatch(element -> element instanceof HubElement.Paragraph paragraph
                        && paragraph.id().equals("time-kept")
                        && paragraph.text().fallback().contains("moons (acme:moons)"));
        for (String id : List.of("time-set", "time-dawn", "time-midday", "time-dusk", "time-midnight", "time-pause")) {
            assertThat(button(hub, id).unavailable()).as(id).isPresent();
        }
        click(ana, hub, "time-hour", "12");
        HubView.View after = click(ana, hub, "time-set", null);
        click(ana, hub, "time-pause", null);

        assertThat(after.notice()).contains("moons (acme:moons)");
        assertThat(platform.times.written).isEmpty();
    }

    @Test
    void anotherWorldIsNotGreyedByTheKeptOne() {
        platform.modCatalog.add("acme:moons", false);
        ControlCoreApi.get().world().keepsTime("acme:moons", "default");
        platform.commandPermissions.grantTime(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "time-world", "nether");

        assertThat(button(hub, "time-set").unavailable()).isEmpty();
        assertThat(hub.current().elements())
                .noneMatch(element -> element instanceof HubElement.Paragraph paragraph
                        && paragraph.id().equals("time-kept"));
    }

    @Test
    void closingTheDeclarationUngreysTheButtonsOnTheNextDrawing() {
        platform.modCatalog.add("acme:moons", false);
        var handle = ControlCoreApi.get().world().keepsTime("acme:moons", "default");
        platform.commandPermissions.grantTime(ana.id());
        assertThat(button(open(ana), "time-set").unavailable()).isPresent();

        handle.close();

        assertThat(button(open(ana), "time-set").unavailable()).isEmpty();
    }
}
