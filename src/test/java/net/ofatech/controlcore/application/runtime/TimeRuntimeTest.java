package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.TimeApi;
import net.ofatech.controlcore.api.WorldApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CC-118: Hytale's own time and pause, with Hytale's permissions, History, and the mod that keeps a world's time. */
class TimeRuntimeTest extends RuntimeTestBase {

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
    private WorldApi builderWorld;
    private TimeApi trusted;
    private TimeApi asBuilder;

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
        platform.commandPermissions.grantTime(builder.id());
        platform.commandPermissions.grantTime(admin.id());
        platform.times.world("default", 14 * 60 + 30, 3, false);
        platform.times.world("nether", 6 * 60, 9, true);
        trustedWorld = ControlCoreApi.get().world();
        builderWorld = trustedWorld.actingFor(builder.id());
        trusted = trustedWorld.time();
        asBuilder = builderWorld.time();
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

    private long timeRecords() {
        return platform.changeLog.records.stream()
                .filter(record -> record.kind() == Kind.TIME)
                .count();
    }

    private TimeApi.Time of(TimeApi api, String world) {
        return api.list().stream()
                .filter(time -> time.world().equals(world))
                .findFirst()
                .orElseThrow();
    }

    // ---- the list

    @Test
    void listsEachWorldsTimeDayAndPause() {
        TimeApi.Time time = of(asBuilder, "default");
        assertThat(time.hour()).isEqualTo(14);
        assertThat(time.minute()).isEqualTo(30);
        assertThat(time.day()).isEqualTo(3);
        assertThat(time.paused()).isFalse();
        assertThat(of(asBuilder, "nether").paused()).isTrue();
        assertThat(time.keptBy()).isEmpty();
    }

    @Test
    void listIsEmptyForSomebodyHytaleLetsUseNoTimeCommand() {
        assertThat(trustedWorld.actingFor(stranger.id()).time().list()).isEmpty();
        assertThat(trusted.list()).hasSize(2);
    }

    @Test
    void justThePauseCommandIsEnoughToSeeTheTime() {
        platform.commandPermissions.set(stranger.id(), "time pause", true);
        assertThat(trustedWorld.actingFor(stranger.id()).time().list()).hasSize(2);
    }

    @Test
    void listIsEmptyWhenThePermissionCannotBeResolved() {
        platform.commandPermissions.fails = true;
        assertThat(asBuilder.list()).isEmpty();
    }

    // ---- the hour

    @Test
    void setTheHourChangesHytalesTimeAndWritesHistoryWithBeforeAndAfter() {
        Result<String> done = asBuilder.set("default", 16.5).join();

        assertThat(done.value()).isEqualTo("default");
        assertThat(platform.times.read("default").orElseThrow().at()).isEqualTo("16:30");
        ChangeRecord record = last();
        assertThat(record.kind()).isEqualTo(Kind.TIME);
        assertThat(record.target()).isEqualTo("default");
        assertThat(record.oldValue()).isEqualTo("14:30|3|");
        assertThat(record.newValue()).isEqualTo("16:30|3|");
        assertThat(record.actor().player()).contains(builder.id());
        assertThat(record.source()).isEqualTo(ChangeRecord.Source.API);
    }

    @Test
    void anEarlierHourGoesToTheNextDayAndHistoryShowsTheNewDay() {
        ok(asBuilder.set("default", 8).join());
        assertThat(last().newValue()).isEqualTo("08:00|4|");
    }

    @Test
    void setTheHourIsRefusedWithoutHytalesHourPermission() {
        platform.commandPermissions.set(builder.id(), "time <1>", false);
        assertThat(code(asBuilder.set("default", 12).join())).isEqualTo("Time.Forbidden");
        assertThat(platform.times.written).isEmpty();
        assertThat(timeRecords()).isZero();
    }

    @Test
    void theHourPermissionIsNotThePausePermission() {
        platform.commandPermissions.set(builder.id(), "time pause", false);
        ok(asBuilder.set("default", 12).join());
        platform.commandPermissions.set(builder.id(), "time pause", true);
        platform.commandPermissions.set(builder.id(), "time <1>", false);
        assertThat(code(asBuilder.set("default", 12).join())).isEqualTo("Time.Forbidden");
    }

    @Test
    void setTheHourIsRefusedWhenThePermissionCannotBeResolved() {
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.set("default", 12).join())).isEqualTo("Time.PermissionUnknown");
        assertThat(platform.times.written).isEmpty();
        assertThat(timeRecords()).isZero();
    }

    @Test
    void aCommandHytaleDoesNotHaveIsRefusedAsUnknown() {
        assertThat(code(trustedWorld
                        .actingFor(stranger.id())
                        .time()
                        .set("default", 12)
                        .join()))
                .isEqualTo("Time.PermissionUnknown");
    }

    @Test
    void anHourOutsideTheDayIsRefusedAndTheEdgesAreAllowed() {
        for (double bad : new double[] {-0.01, 24.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThat(code(asBuilder.set("default", bad).join())).isEqualTo("Time.BadHour");
        }
        assertThat(platform.times.written).isEmpty();
        ok(asBuilder.set("default", 0).join());
        ok(asBuilder.set("default", 24).join());
    }

    @Test
    void aWorldThatIsNotThereIsRefusedAndTheNameIsMatchedWithoutCase() {
        assertThat(code(asBuilder.set("nowhere", 12).join())).isEqualTo("Time.UnknownWorld");
        assertThat(code(asBuilder.set("", 12).join())).isEqualTo("Time.UnknownWorld");
        assertThat(asBuilder.set("NETHER", 12).join().value()).isEqualTo("nether");
        assertThat(timeRecords()).isEqualTo(1);
    }

    @Test
    void aWorldThatDoesNotAnswerFailsCleanlyWithNoHistory() {
        platform.times.fails = true;
        assertThat(code(asBuilder.set("default", 12).join())).isEqualTo("Time.Failed");
        assertThat(timeRecords()).isZero();
    }

    // ---- the named times

    @Test
    void eachNamedTimeNeedsItsOwnHytalePermission() {
        for (TimeApi.Period period : TimeApi.Period.values()) {
            String command = "time " + period.name().toLowerCase();
            platform.commandPermissions.set(builder.id(), command, false);
            assertThat(code(asBuilder.set("default", period).join()))
                    .as(command)
                    .isEqualTo("Time.Forbidden");
            for (TimeApi.Period other : TimeApi.Period.values()) {
                if (other != period) {
                    ok(asBuilder.set("default", other).join());
                }
            }
            platform.commandPermissions.set(builder.id(), command, true);
            ok(asBuilder.set("default", period).join());
        }
    }

    @Test
    void aNamedTimeIsRecordedAndRefusedWhenThePermissionCannotBeResolved() {
        ok(asBuilder.set("default", TimeApi.Period.MIDDAY).join());
        assertThat(last().newValue()).isEqualTo("12:00|4|");
        long before = timeRecords();
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.set("default", TimeApi.Period.DAWN).join())).isEqualTo("Time.PermissionUnknown");
        assertThat(timeRecords()).isEqualTo(before);
    }

    // ---- the pause

    @Test
    void pauseAndResumeSetTheStateAndWriteHistory() {
        ok(asBuilder.setPaused("default", true).join());
        assertThat(platform.times.read("default").orElseThrow().paused()).isTrue();
        assertThat(last().oldValue()).isEqualTo("14:30|3|");
        assertThat(last().newValue()).isEqualTo("14:30|3|paused");
        ok(asBuilder.setPaused("default", false).join());
        assertThat(platform.times.read("default").orElseThrow().paused()).isFalse();
        assertThat(last().oldValue()).isEqualTo("14:30|3|paused");
        assertThat(last().kind()).isEqualTo(Kind.TIME);
    }

    @Test
    void pausingWhatIsAlreadyPausedChangesAndRecordsNothing() {
        assertThat(asBuilder.setPaused("nether", true).join().value()).isEqualTo("nether");
        assertThat(platform.times.written).isEmpty();
        assertThat(timeRecords()).isZero();
    }

    @Test
    void pauseIsRefusedWithoutHytalesPausePermissionOrWhenItCannotBeResolved() {
        platform.commandPermissions.set(builder.id(), "time pause", false);
        assertThat(code(asBuilder.setPaused("default", true).join())).isEqualTo("Time.Forbidden");
        platform.commandPermissions.set(builder.id(), "time pause", true);
        platform.commandPermissions.fails = true;
        assertThat(code(asBuilder.setPaused("default", true).join())).isEqualTo("Time.PermissionUnknown");
        assertThat(platform.times.written).isEmpty();
        assertThat(timeRecords()).isZero();
    }

    @Test
    void thePausePermissionIsNotTheHourPermission() {
        platform.commandPermissions.set(builder.id(), "time <1>", false);
        ok(asBuilder.setPaused("default", true).join());
    }

    // ---- a mod that keeps the time of a world

    @Test
    void withoutADeclarationNothingIsRefusedForKeeping() {
        ok(trusted.set("default", 12).join());
        ok(trusted.setPaused("default", true).join());
        assertThat(of(trusted, "default").keptBy()).isEmpty();
    }

    @Test
    void aDeclaredWorldRefusesOurTimeAndPauseCallsWithAReasonForEveryoneAndNamesTheMod() {
        platform.modCatalog.add("acme:moons", false);
        trustedWorld.keepsTime("acme:moons", "default");

        assertThat(code(asBuilder.set("default", 12).join())).isEqualTo("Time.Kept");
        assertThat(code(asBuilder.set("default", TimeApi.Period.DUSK).join())).isEqualTo("Time.Kept");
        assertThat(code(asBuilder.setPaused("default", true).join())).isEqualTo("Time.Kept");
        assertThat(code(trusted.set("default", 12).join())).isEqualTo("Time.Kept");
        assertThat(code(trusted.setPaused("default", false).join())).isEqualTo("Time.Kept");
        assertThat(platform.times.written).isEmpty();
        assertThat(timeRecords()).isZero();
        assertThat(of(asBuilder, "default").keptBy()).containsExactly("moons (acme:moons)");
        Result<String> refused = asBuilder.set("default", 12).join();
        assertThat(refused.error().message().fallbackText()).contains("moons (acme:moons)");
    }

    @Test
    void aModThatIsNotRunningKeepsNothingEvenWithAHandleStillOpen() {
        ModInfo off = platform.modCatalog.add("acme:moons", false);
        platform.modCatalog.mods.set(
                0,
                new ModInfo(
                        off.id(),
                        off.name(),
                        off.group(),
                        off.version(),
                        "",
                        off.authors(),
                        "",
                        off.kind(),
                        ModInfo.State.DISABLED,
                        false,
                        false,
                        Optional.empty()));
        trustedWorld.keepsTime("acme:moons", "default");
        trustedWorld.keepsTime("acme:never_loaded", "default");

        ok(asBuilder.set("default", 12).join());
        assertThat(of(asBuilder, "default").keptBy()).isEmpty();
    }

    @Test
    void theDeclaredModIdIsMatchedWithoutCaseAgainstTheRunningMod() {
        platform.modCatalog.add("Acme:Moons", false);
        trustedWorld.keepsTime("acme:moons", "default");

        assertThat(code(asBuilder.set("default", 12).join())).isEqualTo("Time.Kept");
        assertThat(of(asBuilder, "default").keptBy()).containsExactly("Moons (Acme:Moons)");
    }

    @Test
    void onlyTheDeclaredWorldIsKeptAndTheNameIsMatchedWithoutCase() {
        platform.modCatalog.add("acme:moons", false);
        trustedWorld.keepsTime("acme:moons", "NETHER");

        ok(asBuilder.set("default", 12).join());
        assertThat(code(asBuilder.set("nether", 12).join())).isEqualTo("Time.Kept");
        assertThat(of(asBuilder, "default").keptBy()).isEmpty();
    }

    @Test
    void closingTheHandleLetsTimeChangeAgain() {
        platform.modCatalog.add("acme:moons", false);
        Subscription handle = trustedWorld.keepsTime("acme:moons", "default");
        assertThat(code(asBuilder.set("default", 12).join())).isEqualTo("Time.Kept");

        handle.close();
        handle.close();

        ok(asBuilder.set("default", 12).join());
        assertThat(of(asBuilder, "default").keptBy()).isEmpty();
    }

    @Test
    void closingAnOlderHandleDoesNotRemoveANewerDeclarationOfTheSameModAndWorld() {
        platform.modCatalog.add("acme:moons", false);
        Subscription older = trustedWorld.keepsTime("acme:moons", "default");
        Subscription newer = trustedWorld.keepsTime("ACME:Moons", "Default");

        older.close();

        assertThat(code(asBuilder.set("default", 12).join())).isEqualTo("Time.Kept");
        newer.close();
        ok(asBuilder.set("default", 12).join());
    }

    @Test
    void severalModsMayKeepTheSameWorldAndEachOneStopsOnItsOwn() {
        platform.modCatalog.add("acme:moons", false);
        platform.modCatalog.add("acme:tides", false);
        Subscription moons = trustedWorld.keepsTime("acme:moons", "default");
        Subscription tides = trustedWorld.keepsTime("acme:tides", "default");

        assertThat(of(trusted, "default").keptBy()).containsExactly("moons (acme:moons)", "tides (acme:tides)");
        moons.close();
        assertThat(of(trusted, "default").keptBy()).containsExactly("tides (acme:tides)");
        assertThat(code(trusted.set("default", 12).join())).isEqualTo("Time.Kept");
        tides.close();
        ok(trusted.set("default", 12).join());
    }

    @Test
    void aDeclarationOfAModThatIsNotRunningCountsForNothingAndCountsAgainWhenItRuns() {
        trustedWorld.keepsTime("acme:moons", "default");
        ok(trusted.set("default", 12).join());
        assertThat(of(trusted, "default").keptBy()).isEmpty();

        platform.modCatalog.add("acme:moons", false);
        assertThat(code(trusted.set("default", 13).join())).isEqualTo("Time.Kept");
    }

    @Test
    void aModThatIsUnloadedStopsKeepingTheTimeWithoutClosing() {
        platform.modCatalog.add("acme:moons", false);
        trustedWorld.keepsTime("acme:moons", "default");
        assertThat(code(trusted.set("default", 12).join())).isEqualTo("Time.Kept");

        platform.modCatalog.mods.clear();

        ok(trusted.set("default", 12).join());
        assertThat(of(trusted, "default").keptBy()).isEmpty();
    }

    @Test
    void aBlankModOrWorldIsRefused() {
        assertThatThrownBy(() -> trustedWorld.keepsTime(" ", "default")).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> trustedWorld.keepsTime("acme:moons", "")).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> trustedWorld.keepsTime(null, "default")).isInstanceOf(RuntimeException.class);
    }

    @Test
    void onlyAnAdminDeclaresThroughActingFor() {
        platform.modCatalog.add("acme:moons", false);

        builderWorld.keepsTime("acme:moons", "default").close();
        ok(trusted.set("default", 12).join());
        builderWorld.keepsTime("acme:moons", "default");
        ok(trusted.set("default", 13).join());

        trustedWorld.actingFor(admin.id()).keepsTime("acme:moons", "default");
        assertThat(code(trusted.set("default", 14).join())).isEqualTo("Time.Kept");
    }

    @Test
    void permissionIsAskedBeforeTheKeptReason() {
        platform.modCatalog.add("acme:moons", false);
        trustedWorld.keepsTime("acme:moons", "default");
        platform.commandPermissions.set(builder.id(), "time <1>", false);

        assertThat(code(asBuilder.set("default", 12).join())).isEqualTo("Time.Forbidden");
    }

    // ---- actingFor and History

    @Test
    void actingForOnTheWorldSectionCarriesToTheTimeSection() {
        TimeApi them = trustedWorld.actingFor(stranger.id()).time();
        assertThat(code(them.setPaused("default", true).join())).isEqualTo("Time.PermissionUnknown");
        assertThat(trusted.actingFor(stranger.id()).list()).isEmpty();
    }

    @Test
    void aTimeRecordCannotBeRolledBackAndSaysSo() {
        ok(asBuilder.set("default", 16).join());
        long id = last().id();

        Result<?> undone = ControlCoreApi.get().history().rollback(id);

        assertThat(code(undone)).isEqualTo("Time.NoRollback");
        assertThat(undone.error().message().fallbackText()).contains("can't be undone");
        assertThat(platform.times.read("default").orElseThrow().at()).isEqualTo("16:00");
    }
}
