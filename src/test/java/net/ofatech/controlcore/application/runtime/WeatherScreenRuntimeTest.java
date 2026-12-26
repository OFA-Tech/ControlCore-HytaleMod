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
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CC-119: the World tab's Weather part. */
class WeatherScreenRuntimeTest extends RuntimeTestBase {

    private static final String PAGE = "controlcore:world";
    private static final String GONE = "That is no longer available.";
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
        platform.weathers.world("default", "", "");
        platform.weathers.world("nether", "Zone3_Storm", "");
        platform.weathers.world("moon", "Zone1_Rain", "Zone1_Sunny");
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

    private static List<String> weatherButtons(HubView hub) {
        return allButtons(hub).stream()
                .map(HubButton::id)
                .filter(id -> id.startsWith("weather-"))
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

    private long weatherRecords() {
        return platform.changeLog.records.stream()
                .filter(record -> record.kind() == ChangeRecord.Kind.WEATHER)
                .count();
    }

    private ChangeRecord last() {
        return platform.changeLog.records.getLast();
    }

    // ---- who sees what

    @Test
    void aPlayerWithoutAnyWeatherRightHasNoWeatherPartAndNoTab() {
        assertThat(hasWorldTab(ana)).isFalse();
    }

    @Test
    void aPlayerHytaleLetsUseJustWeatherGetSeesTheWeatherButNoButtons() {
        platform.commandPermissions.set(ana.id(), "weather get", true);
        assertThat(hasWorldTab(ana)).isTrue();
        HubView hub = open(ana);
        assertThat(weatherButtons(hub)).isEmpty();
        assertThat(fact(hub, "weather-now")).isPresent();
    }

    @Test
    void eachButtonShowsOnlyWithItsOwnHytalePermission() {
        platform.commandPermissions.set(ana.id(), "weather set", true);
        assertThat(weatherButtons(open(ana))).containsExactly("weather-set");

        platform.commandPermissions.set(ana.id(), "weather set", false);
        platform.commandPermissions.set(ana.id(), "weather reset", true);
        assertThat(weatherButtons(open(ana))).containsExactly("weather-clear");

        platform.commandPermissions.grantWeather(ana.id());
        assertThat(weatherButtons(open(ana))).containsExactly("weather-set", "weather-clear");
    }

    @Test
    void aPermissionThatCannotBeFoundHidesThePartAndTheTab() {
        platform.commandPermissions.grantWeather(ana.id());
        platform.commandPermissions.fails = true;
        assertThat(hasWorldTab(ana)).isFalse();
    }

    @Test
    void withHytalesWeatherPluginOffThereIsNoWeatherPartAndNoTab() {
        platform.commandPermissions.grantWeather(ana.id());
        platform.weathers.on = false;
        assertThat(hasWorldTab(ana)).isFalse();
    }

    @Test
    void aPlayerWithOnlyTimeRightsSeesNoWeatherPart() {
        platform.times.world("default", 14 * 60 + 30, 3, false);
        platform.commandPermissions.grantTime(ana.id());
        HubView hub = open(ana);
        assertThat(hub.current().elements())
                .noneMatch(element -> element instanceof HubElement.Heading heading
                        && heading.id().equals("weather"));
        assertThat(weatherButtons(hub)).isEmpty();
    }

    // ---- what it shows

    @Test
    void thePlayersOwnWorldIsFirstAndShowsItsForcedAndSavedWeather() {
        platform.commandPermissions.grantWeather(ana.id());
        platform.tuning.worlds.put(ana.id(), "moon");
        HubView hub = open(ana);

        assertThat(dropdown(hub, "weather-world").options().keySet()).containsExactly("moon", "default", "nether");
        assertThat(fact(hub, "weather-now").orElseThrow().value().fallback()).isEqualTo("Zone1_Rain");
        assertThat(fact(hub, "weather-saved").orElseThrow().value().fallback()).isEqualTo("Zone1_Sunny");

        click(ana, hub, "weather-world", "default");
        assertThat(fact(hub, "weather-now").orElseThrow().value().fallback()).isEqualTo("Changes by itself");
        assertThat(fact(hub, "weather-saved")).isEmpty();
    }

    @Test
    void theTypeListHoldsTheServersWeatherTypesSorted() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);

        assertThat(dropdown(hub, "weather-type").options().keySet())
                .containsExactly("Zone1_Rain", "Zone1_Sunny", "Zone3_Storm");
    }

    @Test
    void withNoWeatherTypesThereIsNothingToSet() {
        platform.commandPermissions.grantWeather(ana.id());
        platform.weathers.types.clear();
        assertThat(weatherButtons(open(ana))).containsExactly("weather-clear");
    }

    // ---- Set

    @Test
    void setChangesTheChosenWorldAtOnceWhenItHasNoSavedWeather() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);

        click(ana, hub, "weather-type", "Zone1_Rain");
        HubView.View after = click(ana, hub, "weather-set", null);

        assertThat(platform.weathers.read("default").orElseThrow().forced()).isEqualTo("Zone1_Rain");
        assertThat(after.notice()).isEqualTo("Set the weather of default.");
        assertThat(last().kind()).isEqualTo(ChangeRecord.Kind.WEATHER);
        assertThat(last().source()).isEqualTo(ChangeRecord.Source.PANEL);
        assertThat(last().actor().player()).contains(ana.id());
        assertThat(last().oldValue()).isEqualTo("|");
        assertThat(last().newValue()).isEqualTo("Zone1_Rain|Zone1_Rain");
    }

    @Test
    void setInAWorldWithASavedWeatherNamesItAndAsksBeforeReplacingIt() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "weather-world", "moon");
        click(ana, hub, "weather-type", "Zone3_Storm");

        HubView.View asked = click(ana, hub, "weather-set", null);

        assertThat(asked.notice())
                .isEqualTo("moon has its own saved weather: Zone1_Sunny. Setting Zone3_Storm replaces it."
                        + " Press Set weather again to do it.");
        assertThat(platform.weathers.written).isEmpty();
        assertThat(weatherRecords()).isZero();

        HubView.View done = click(ana, hub, "weather-set", null);

        assertThat(done.notice()).isEqualTo("Set the weather of moon.");
        assertThat(platform.weathers.read("moon").orElseThrow().saved()).isEqualTo("Zone3_Storm");
        assertThat(last().oldValue()).isEqualTo("Zone1_Rain|Zone1_Sunny");
    }

    @Test
    void aWorldWhoseWeatherIsOnlyForcedLiveLosesNothingSoSetDoesNotAsk() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "weather-world", "nether");
        click(ana, hub, "weather-type", "Zone1_Rain");

        click(ana, hub, "weather-set", null);

        assertThat(platform.weathers.read("nether").orElseThrow().forced()).isEqualTo("Zone1_Rain");
    }

    @Test
    void theSecondPressOnlyCountsForTheSameWorldAndTheSameWeather() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "weather-world", "moon");
        click(ana, hub, "weather-type", "Zone3_Storm");
        click(ana, hub, "weather-set", null);

        click(ana, hub, "weather-type", "Zone1_Rain");
        HubView.View again = click(ana, hub, "weather-set", null);
        assertThat(again.notice()).contains("Setting Zone1_Rain replaces it");
        assertThat(platform.weathers.written).isEmpty();

        click(ana, hub, "weather-world", "default");
        click(ana, hub, "weather-world", "moon");
        HubView.View afterMove = click(ana, hub, "weather-set", null);
        assertThat(afterMove.notice()).contains("replaces it");
        assertThat(platform.weathers.written).isEmpty();
    }

    @Test
    void anotherButtonBetweenThePressesStartsTheQuestionAgain() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "weather-world", "moon");
        click(ana, hub, "weather-type", "Zone3_Storm");
        click(ana, hub, "weather-set", null);

        HubView.View clear = click(ana, hub, "weather-clear", null);
        assertThat(clear.notice()).contains("clears it").doesNotContain("Set the weather");
        assertThat(platform.weathers.written).isEmpty();

        HubView.View set = click(ana, hub, "weather-set", null);
        assertThat(set.notice()).contains("replaces it");
        assertThat(platform.weathers.written).isEmpty();
    }

    @Test
    void settingWhatIsAlreadyForcedAndSavedDoesNotAskAndChangesNothing() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "weather-world", "moon");
        click(ana, hub, "weather-type", "Zone1_Rain");
        click(ana, hub, "weather-set", null);
        click(ana, hub, "weather-set", null);
        platform.weathers.written.clear();
        long before = weatherRecords();

        HubView.View after = click(ana, hub, "weather-set", null);

        assertThat(after.notice()).isEqualTo("Set the weather of moon.");
        assertThat(platform.weathers.written).isEmpty();
        assertThat(weatherRecords()).isEqualTo(before);
    }

    // ---- Let it change again

    @Test
    void letItChangeAgainAsksWhenTheWorldHasASavedWeatherThenClearsIt() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "weather-world", "moon");

        HubView.View asked = click(ana, hub, "weather-clear", null);

        assertThat(asked.notice())
                .isEqualTo("moon has its own saved weather: Zone1_Sunny. Letting it change again clears it."
                        + " Press Let it change again once more to do it.");
        assertThat(platform.weathers.read("moon").orElseThrow().forced()).isEqualTo("Zone1_Rain");

        HubView.View done = click(ana, hub, "weather-clear", null);

        assertThat(done.notice()).isEqualTo("The weather of moon changes by itself again.");
        assertThat(platform.weathers.read("moon").orElseThrow().saved()).isEmpty();
        assertThat(last().newValue()).isEqualTo("|");
    }

    @Test
    void letItChangeAgainDoesNotAskWhereNothingIsSaved() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "weather-world", "nether");

        click(ana, hub, "weather-clear", null);

        assertThat(platform.weathers.read("nether").orElseThrow().forced()).isEmpty();
    }

    @Test
    void letItChangeAgainWhereNothingIsForcedOrSavedChangesAndRecordsNothing() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);

        HubView.View after = click(ana, hub, "weather-clear", null);

        assertThat(after.notice()).isEqualTo("The weather of default changes by itself again.");
        assertThat(platform.weathers.written).isEmpty();
        assertThat(weatherRecords()).isZero();
    }

    // ---- rights asked again at the press

    @Test
    void aPermissionLostAfterTheDrawingRefusesThePress() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);

        platform.commandPermissions.set(ana.id(), "weather set", false);
        HubView.View set = click(ana, hub, "weather-set", null);

        assertThat(set.notice()).isEqualTo(GONE);
        assertThat(platform.weathers.written).isEmpty();
    }

    @Test
    void aClearPermissionLostAfterTheDrawingRefusesThePress() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);

        platform.commandPermissions.set(ana.id(), "weather reset", false);
        HubView.View clear = click(ana, hub, "weather-clear", null);

        assertThat(clear.notice()).isEqualTo(GONE);
        assertThat(platform.weathers.written).isEmpty();
    }

    @Test
    void aSetPermissionThatCannotBeResolvedAfterTheDrawingRefusesThePressWithoutAskingTheQuestion() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "weather-world", "moon");

        platform.commandPermissions.fails = true;
        HubView.View set = click(ana, hub, "weather-set", null);

        assertThat(set.notice()).isEqualTo(GONE);
        assertThat(platform.weathers.written).isEmpty();
    }

    @Test
    void aClearPermissionThatCannotBeResolvedAfterTheDrawingRefusesThePressWithoutAskingTheQuestion() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "weather-world", "moon");

        platform.commandPermissions.fails = true;
        HubView.View clear = click(ana, hub, "weather-clear", null);

        assertThat(clear.notice()).isEqualTo(GONE);
        assertThat(platform.weathers.written).isEmpty();
    }

    @Test
    void aPermissionLostBetweenTheQuestionAndTheSecondPressRefusesIt() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        click(ana, hub, "weather-world", "moon");
        click(ana, hub, "weather-set", null);

        platform.commandPermissions.set(ana.id(), "weather set", false);
        click(ana, hub, "weather-set", null);

        assertThat(platform.weathers.written).isEmpty();
    }

    @Test
    void aWorldThatDoesNotAnswerSaysSoOnThePanel() {
        platform.commandPermissions.grantWeather(ana.id());
        HubView hub = open(ana);
        platform.weathers.fails = true;

        HubView.View after = click(ana, hub, "weather-set", null);

        assertThat(after.notice()).isEqualTo("That didn't work. The server log has the details.");
        assertThat(weatherRecords()).isZero();
    }
}
