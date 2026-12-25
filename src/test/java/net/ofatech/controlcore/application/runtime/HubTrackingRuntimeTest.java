package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubTrackingApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.Tracked;
import net.ofatech.controlcore.domain.model.hud.TrackedBox;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubTrackingRuntimeTest extends RuntimeTestBase {

    private static final String HUNT = "mymod:hunt";

    private PlayerInfo ana;
    private PlayerInfo ben;
    private HubTrackingApi tracking;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        ana = join("Ana");
        ben = join("Ben");
        tracking = ControlCoreApi.get().hub().tracking();
    }

    @Test
    void theBoxShowsOnlyToItsPlayerAndTheNewestTrackWins() {
        tracking.track(ana.id(), hunt().withProgress(3, 10));
        tick();

        assertThat(box(ana)).contains(new TrackedBox("Hunt", "Find the wolf", "3 / 10", 0.3, ""));
        assertThat(box(ben)).isEmpty();
        assertThat(tracking.of(ana.id())).contains(HUNT);

        tracking.track(ana.id(), Tracked.of("other:ore", Text.of("Ore"), Text.of("Dig")));
        tick();

        assertThat(box(ana)).map(TrackedBox::title).contains("Ore");
        assertThat(tracking.of(ana.id())).contains("other:ore");
    }

    @Test
    void updateAndEndLeaveAnotherModsBoxAlone() {
        tracking.track(ana.id(), hunt());

        tracking.update(ana.id(), "other:ore", Tracked.of("other:ore", Text.of("Ore"), Text.of("Dig")));
        tracking.end(ana.id(), "other:ore");
        tick();
        assertThat(box(ana)).map(TrackedBox::title).contains("Hunt");

        tracking.update(ana.id(), HUNT, Tracked.of(HUNT, Text.of("Hunt"), Text.of("Kill it")));
        tick();
        assertThat(box(ana)).map(TrackedBox::line).contains("Kill it");

        tracking.end(ana.id(), HUNT);
        tick();
        assertThat(box(ana)).isEmpty();
        assertThat(tracking.of(ana.id())).isEmpty();
    }

    @Test
    void theScreenIsDrawnByTheOnceASecondTimerOnly() {
        tracking.track(ana.id(), hunt());

        assertThat(box(ana)).isEmpty();
        assertThat(platform.scheduler.entries)
                .anyMatch(entry -> !entry.cancelled && Duration.ofSeconds(1).equals(entry.period));
    }

    @Test
    void theCountdownFollowsTheClockAndStaysAtZero() {
        tracking.track(ana.id(), hunt().until(platform.clock.now.plus(Duration.ofSeconds(3725))));
        tick();
        assertThat(box(ana)).map(TrackedBox::countdown).contains("1:02:05");

        platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(3660));
        tick();
        assertThat(box(ana)).map(TrackedBox::countdown).contains("1:05");
        // Part of a second left still counts as a whole one, so 0:00 shows only at the end.
        platform.clock.now = platform.clock.now.plus(Duration.ofMillis(64_500));
        tick();
        assertThat(box(ana)).map(TrackedBox::countdown).contains("0:01");

        platform.clock.now = platform.clock.now.plus(Duration.ofHours(1));
        tick();
        assertThat(box(ana)).map(TrackedBox::countdown).contains("0:00");
    }

    @Test
    void theBoxComesBackAfterLeavingAndJoining() {
        tracking.track(ana.id(), hunt());
        tick();
        platform.connectedPublisher.publish(new PlayerLeft(ana));
        platform.players.leave(ana);
        platform.overlay.tracked.clear();
        tick();
        assertThat(box(ana)).isEmpty();

        ana = join("Ana");
        tick();

        assertThat(box(ana)).map(TrackedBox::title).contains("Hunt");
    }

    @Test
    void aPlayerWhoHidesItOrTheWholeHudDoesNotSeeIt() {
        tracking.track(ana.id(), hunt());
        tick();

        ControlCoreApi.get().huds().setHidden(ana.id(), true);
        tick();
        assertThat(box(ana)).isEmpty();
        ControlCoreApi.get().huds().setHidden(ana.id(), false);
        tick();
        assertThat(box(ana)).isPresent();

        assertThat(platform.commands
                        .run("cc-pref", ana, Map.of("id", "controlcore:hud.tracked", "value", "false"))
                        .isSuccess())
                .isTrue();
        tick();
        assertThat(box(ana)).isEmpty();
        assertThat(tracking.of(ana.id())).contains(HUNT);
    }

    @Test
    void thePlayerStopsItWithTheCommandOrTheHomeCard() {
        tracking.track(ana.id(), hunt());
        tick();
        assertThat(platform.commands.run("cc-untrack", ana, Map.of()).isSuccess())
                .isTrue();
        tick();
        assertThat(box(ana)).isEmpty();
        assertThat(platform.commands.run("cc-untrack", ana, Map.of()).error().code())
                .isEqualTo("Hub.NothingTracked");

        tracking.track(ana.id(), hunt());
        HubView hub = home(ana);
        assertThat(hub.current().elements())
                .filteredOn(element -> element.id().equals("tracked"))
                .singleElement()
                .isInstanceOf(HubElement.CardGrid.class);

        hub.click("controlcore:home", "", "tracked/stop", Optional.empty());

        assertThat(tracking.of(ana.id())).isEmpty();
        assertThat(home(ana).current().elements())
                .noneMatch(element -> element.id().equals("tracked"));
    }

    @Test
    void valuesThatCannotBeDrawnAreRefused() {
        assertThatThrownBy(() -> hunt().withProgress(11, 10)).hasMessageContaining("progress");
        assertThatThrownBy(() -> hunt().withProgress(0, 0)).hasMessageContaining("progress");
        assertThatThrownBy(() -> tracking.update(ana.id(), HUNT, Tracked.of("a:b", Text.of("t"), Text.of("l"))))
                .hasMessageContaining("id");
    }

    private Tracked hunt() {
        return Tracked.of(HUNT, Text.of("Hunt"), Text.of("Find the wolf"));
    }

    private PlayerInfo join(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.connectedPublisher.publish(new PlayerJoined(player));
        return player;
    }

    private void tick() {
        platform.scheduler.entries.stream()
                .filter(entry -> !entry.cancelled && Duration.ofSeconds(1).equals(entry.period))
                .forEach(entry -> entry.work.run());
    }

    private Optional<TrackedBox> box(PlayerInfo player) {
        return platform.overlay.tracked.getOrDefault(player.id(), Optional.empty());
    }

    private HubView home(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of()).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }
}
