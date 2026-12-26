package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.WeatherApi;
import net.ofatech.controlcore.api.WorldApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CC-119: Hytale's own forced weather, with Hytale's permissions and History. */
class WeatherRuntimeTest extends RuntimeTestBase {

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
    private PlayerInfo builder;
    private PlayerInfo stranger;
    private WorldApi trustedWorld;
    private WeatherApi trusted;
    private WeatherApi asBuilder;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        builder = platform.players.join("Builder");
        stranger = platform.players.join("Stranger");
        for (PlayerInfo player : List.of(builder, stranger)) {
            platform.deniedNodesFor.put(player.id(), FakePlatform.andActionNodes(ADMIN_NODES));
        }
        for (PlayerInfo player : List.of(admin, builder, stranger)) {
            platform.connectedPublisher.publish(new PlayerJoined(player));
        }
        platform.commandPermissions.grantWeather(builder.id());
        platform.commandPermissions.grantWeather(admin.id());
        platform.weathers.world("default", "", "");
        platform.weathers.world("nether", "Zone3_Storm", "");
        platform.weathers.world("moon", "Zone1_Rain", "Zone1_Sunny");
        trustedWorld = ControlCoreApi.get().world();
        trusted = trustedWorld.weather();
        asBuilder = trustedWorld.actingFor(builder.id()).weather();
    }

    private static String code(Result<?> result) {
        assertThat(result.isFailure()).as("%s", result).isTrue();
        return result.error().code();
    }

    private static void ok(Result<?> result) {
        assertThat(result.isSuccess()).as("%s", result).isTrue();
    }

    private ChangeRecord last() {
        return platform.changeLog.records.getLast();
    }

    private long weatherRecords() {
        return platform.changeLog.records.stream()
                .filter(record -> record.kind() == Kind.WEATHER)
                .count();
    }

    private WeatherApi.Sky of(WeatherApi api, String world) {
        return api.list().stream()
                .filter(sky -> sky.world().equals(world))
                .findFirst()
                .orElseThrow();
    }

    // ---- the list and the types

    @Test
    void listsEachWorldsForcedAndSavedWeather() {
        assertThat(of(asBuilder, "default").forced()).isEmpty();
        assertThat(of(asBuilder, "default").saved()).isEmpty();
        assertThat(of(asBuilder, "nether").forced()).contains("Zone3_Storm");
        assertThat(of(asBuilder, "nether").saved()).isEmpty();
        assertThat(of(asBuilder, "moon").forced()).contains("Zone1_Rain");
        assertThat(of(asBuilder, "moon").saved()).contains("Zone1_Sunny");
        assertThat(asBuilder.list()).extracting(WeatherApi.Sky::world).containsExactly("default", "moon", "nether");
    }

    @Test
    void listAndTypesAreEmptyForSomebodyHytaleLetsUseNoWeatherCommand() {
        WeatherApi nobody = trustedWorld.actingFor(stranger.id()).weather();
        platform.commandPermissions.set(stranger.id(), "weather get", false);
        platform.commandPermissions.set(stranger.id(), "weather set", false);
        platform.commandPermissions.set(stranger.id(), "weather reset", false);
        assertThat(nobody.list()).isEmpty();
        assertThat(nobody.types()).isEmpty();
    }

    @Test
    void justTheGetCommandIsEnoughToSee() {
        platform.commandPermissions.set(stranger.id(), "weather get", true);
        WeatherApi see = trustedWorld.actingFor(stranger.id()).weather();
        assertThat(see.list()).hasSize(3);
        assertThat(see.types()).isNotEmpty();
        assertThat(code(see.set("default", "Zone1_Rain").join())).isEqualTo("Weather.PermissionUnknown");
    }

    @Test
    void justTheSetCommandIsEnoughToSeeToo() {
        platform.commandPermissions.set(stranger.id(), "weather set", true);
        assertThat(trustedWorld.actingFor(stranger.id()).weather().list()).hasSize(3);
    }

    @Test
    void listAndTypesAreEmptyWhenThePermissionCannotBeResolved() {
        platform.commandPermissions.fails = true;
        assertThat(asBuilder.list()).isEmpty();
        assertThat(asBuilder.types()).isEmpty();
    }

    @Test
    void typesAreSortedAndATrustedModSeesThemWithoutAnyPermission() {
        platform.weathers.types.clear();
        platform.weathers.types.addAll(List.of("Zone3_Storm", "Zone1_Sunny", "Zone1_Rain"));
        assertThat(trusted.types()).containsExactly("Zone1_Rain", "Zone1_Sunny", "Zone3_Storm");
        assertThat(asBuilder.types()).containsExactly("Zone1_Rain", "Zone1_Sunny", "Zone3_Storm");
        assertThat(trusted.list()).hasSize(3);
    }

    // ---- set

    @Test
    void setForcesAndSavesTheWeatherAndWritesHistoryWithBeforeAndAfter() {
        Result<String> result = asBuilder.set("default", "Zone1_Rain").join();

        ok(result);
        assertThat(result.value()).isEqualTo("default");
        assertThat(platform.weathers.read("default").orElseThrow().forced()).isEqualTo("Zone1_Rain");
        assertThat(platform.weathers.read("default").orElseThrow().saved()).isEqualTo("Zone1_Rain");
        assertThat(last().kind()).isEqualTo(Kind.WEATHER);
        assertThat(last().target()).isEqualTo("default");
        assertThat(last().oldValue()).isEqualTo("|");
        assertThat(last().newValue()).isEqualTo("Zone1_Rain|Zone1_Rain");
        assertThat(last().actor().player()).contains(builder.id());
        assertThat(last().source()).isEqualTo(ChangeRecord.Source.API);
    }

    @Test
    void historyKeepsTheLiveWeatherAndTheSavedOneApart() {
        ok(asBuilder.set("nether", "Zone1_Sunny").join());
        assertThat(last().oldValue()).isEqualTo("Zone3_Storm|");
        assertThat(last().newValue()).isEqualTo("Zone1_Sunny|Zone1_Sunny");
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        assertThat(last().oldValue()).isEqualTo("Zone1_Rain|Zone1_Sunny");
    }

    @Test
    void theTypeIsMatchedWithoutCaseAndKeptAsHytalesId() {
        ok(asBuilder.set("DEFAULT", "zone1_RAIN").join());
        assertThat(platform.weathers.read("default").orElseThrow().forced()).isEqualTo("Zone1_Rain");
    }

    @Test
    void aTypeHytaleDoesNotHaveIsRefusedAndNothingIsWritten() {
        for (String bad : List.of("Hail", "", "  ", "Unknown", "unknown", "Zone1_Rain ; x")) {
            assertThat(code(asBuilder.set("default", bad).join())).as(bad).isEqualTo("Weather.UnknownType");
        }
        assertThat(code(asBuilder.set("default", null).join())).isEqualTo("Weather.UnknownType");
        assertThat(platform.weathers.written).isEmpty();
        assertThat(weatherRecords()).isZero();
    }

    @Test
    void aWorldThatIsNotThereIsRefusedAndTheNameIsMatchedWithoutCase() {
        assertThat(code(asBuilder.set("mars", "Zone1_Rain").join())).isEqualTo("Weather.UnknownWorld");
        assertThat(code(asBuilder.set(null, "Zone1_Rain").join())).isEqualTo("Weather.UnknownWorld");
        assertThat(code(asBuilder.clear("mars").join())).isEqualTo("Weather.UnknownWorld");
        ok(asBuilder.set("NETHER", "Zone1_Rain").join());
        assertThat(platform.weathers.read("nether").orElseThrow().forced()).isEqualTo("Zone1_Rain");
    }

    @Test
    void setIsRefusedWithoutHytalesSetPermissionAndTheResetPermissionDoesNotHelp() {
        platform.commandPermissions.set(builder.id(), "weather set", false);
        assertThat(code(asBuilder.set("default", "Zone1_Rain").join())).isEqualTo("Weather.Forbidden");
        ok(asBuilder.clear("nether").join());
        assertThat(platform.weathers.read("default").orElseThrow().forced()).isEmpty();
        assertThat(weatherRecords()).isEqualTo(1);
    }

    @Test
    void setIsRefusedWhenThePermissionCannotBeResolved() {
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.set("default", "Zone1_Rain").join())).isEqualTo("Weather.PermissionUnknown");
        assertThat(code(asBuilder.clear("nether").join())).isEqualTo("Weather.PermissionUnknown");
        assertThat(platform.weathers.written).isEmpty();
        assertThat(weatherRecords()).isZero();
    }

    @Test
    void aCommandHytaleDoesNotHaveIsRefusedAsUnknown() {
        WeatherApi other = trustedWorld.actingFor(stranger.id()).weather();
        assertThat(code(other.set("default", "Zone1_Rain").join())).isEqualTo("Weather.PermissionUnknown");
        assertThat(code(other.clear("default").join())).isEqualTo("Weather.PermissionUnknown");
    }

    @Test
    void theRightIsAskedBeforeTheTypeAndTheWorldAreLookedAt() {
        platform.commandPermissions.set(builder.id(), "weather set", false);
        assertThat(code(asBuilder.set("mars", "Hail").join())).isEqualTo("Weather.Forbidden");
        platform.commandPermissions.set(builder.id(), "weather set", true);
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.set("mars", "Hail").join())).isEqualTo("Weather.PermissionUnknown");
    }

    @Test
    void settingWhatIsAlreadyForcedAndSavedChangesAndRecordsNothing() {
        ok(asBuilder.set("default", "Zone1_Rain").join());
        platform.weathers.written.clear();
        long before = weatherRecords();

        Result<String> again = asBuilder.set("default", "Zone1_Rain").join();

        assertThat(again.value()).isEqualTo("default");
        assertThat(platform.weathers.written).isEmpty();
        assertThat(weatherRecords()).isEqualTo(before);
    }

    @Test
    void theSameWeatherForcedButNotSavedIsStillSavedAndRecorded() {
        ok(asBuilder.set("nether", "Zone3_Storm").join());
        assertThat(platform.weathers.read("nether").orElseThrow().saved()).isEqualTo("Zone3_Storm");
        assertThat(last().oldValue()).isEqualTo("Zone3_Storm|");
        assertThat(last().newValue()).isEqualTo("Zone3_Storm|Zone3_Storm");
    }

    // ---- clear

    @Test
    void clearLetsTheWeatherChangeAgainDropsTheSavedOneAndWritesHistory() {
        ok(asBuilder.clear("moon").join());

        assertThat(platform.weathers.read("moon").orElseThrow().forced()).isEmpty();
        assertThat(platform.weathers.read("moon").orElseThrow().saved()).isEmpty();
        assertThat(last().kind()).isEqualTo(Kind.WEATHER);
        assertThat(last().oldValue()).isEqualTo("Zone1_Rain|Zone1_Sunny");
        assertThat(last().newValue()).isEqualTo("|");
        assertThat(last().actor().player()).contains(builder.id());
    }

    @Test
    void clearingWhatIsNeitherForcedNorSavedChangesAndRecordsNothing() {
        assertThat(asBuilder.clear("default").join().value()).isEqualTo("default");
        assertThat(platform.weathers.written).isEmpty();
        assertThat(weatherRecords()).isZero();
    }

    @Test
    void clearingAWorldWithOnlyASavedWeatherDropsItAndRecordsIt() {
        platform.weathers.world("dusk", "", "Zone1_Sunny");

        ok(asBuilder.clear("dusk").join());

        assertThat(platform.weathers.read("dusk").orElseThrow().saved()).isEmpty();
        assertThat(last().oldValue()).isEqualTo("|Zone1_Sunny");
        assertThat(last().newValue()).isEqualTo("|");
    }

    @Test
    void clearingAWeatherThatWasOnlyForcedIsRecorded() {
        ok(asBuilder.clear("nether").join());
        assertThat(last().oldValue()).isEqualTo("Zone3_Storm|");
        assertThat(last().newValue()).isEqualTo("|");
    }

    // ---- failures

    @Test
    void aWorldThatDoesNotAnswerFailsCleanlyWithNoHistory() {
        platform.weathers.fails = true;
        assertThat(code(asBuilder.set("default", "Zone1_Rain").join())).isEqualTo("Weather.Failed");
        assertThat(code(asBuilder.clear("nether").join())).isEqualTo("Weather.Failed");
        assertThat(weatherRecords()).isZero();
    }

    @Test
    void withHytalesWeatherPluginOffEveryCallSaysSoAndNothingIsListed() {
        platform.weathers.on = false;
        assertThat(asBuilder.available()).isFalse();
        assertThat(code(asBuilder.set("default", "Zone1_Rain").join())).isEqualTo("Weather.Unavailable");
        assertThat(code(trusted.clear("nether").join())).isEqualTo("Weather.Unavailable");
        assertThat(asBuilder.list()).isEmpty();
        assertThat(asBuilder.types()).isEmpty();
        assertThat(trusted.list()).isEmpty();
        assertThat(platform.weathers.written).isEmpty();
    }

    // ---- who and History

    @Test
    void aTrustedModNeedsNoPermissionAndHistoryNamesNoPlayer() {
        ok(trusted.set("default", "Zone1_Rain").join());
        assertThat(last().actor().player()).isEmpty();
        ok(trusted.clear("default").join());
        assertThat(weatherRecords()).isEqualTo(2);
    }

    @Test
    void actingForOnTheWorldSectionCarriesToTheWeatherSection() {
        WeatherApi them = trustedWorld.actingFor(stranger.id()).weather();
        assertThat(code(them.clear("nether").join())).isEqualTo("Weather.PermissionUnknown");
        assertThat(trusted.actingFor(stranger.id()).list()).isEmpty();
    }

    @Test
    void historyShowsTheWeatherInWordsWithoutRollback() {
        ok(asBuilder.set("moon", "Zone3_Storm").join());
        ok(asBuilder.clear("moon").join());
        ok(asBuilder.set("nether", "Zone1_Sunny").join());

        List<HistoryApi.Change> changes =
                ControlCoreApi.get().history().list(Optional.of(HistoryApi.Kind.WEATHER), "", 9);

        assertThat(changes).hasSize(3);
        HistoryApi.Change set = changes.get(2);
        assertThat(set.what()).contains("moon");
        assertThat(set.before()).isEqualTo("Zone1_Rain, saved: Zone1_Sunny");
        assertThat(set.after()).isEqualTo("Zone3_Storm");
        assertThat(changes.get(1).after()).isEqualTo("normal weather");
        assertThat(changes.get(0).before()).isEqualTo("Zone3_Storm, not saved");
        assertThat(changes).noneMatch(HistoryApi.Change::canRollback);
    }

    @Test
    void aWeatherRecordCannotBeRolledBackAndSaysSo() {
        ok(asBuilder.set("default", "Zone1_Rain").join());
        long id = last().id();

        Result<?> undone = ControlCoreApi.get().history().rollback(id);

        assertThat(code(undone)).isEqualTo("Weather.NoRollback");
        assertThat(undone.error().message().fallbackText()).contains("can't be undone");
        assertThat(platform.weathers.read("default").orElseThrow().forced()).isEqualTo("Zone1_Rain");
    }
}
