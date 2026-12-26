package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HealthApi;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.api.PlayerGuard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Health names the mod whose player guard fails, and only that mod. */
class PlayerActsHealthRuntimeTest extends RuntimeTestBase {

    private static final String MOONS = "acme:moons";
    private static final String STARS = "acme:stars";

    private PlayerInfo friend;
    private volatile boolean moonsThrow;
    private volatile boolean moonsReasonThrows;
    private volatile boolean moonsStops;
    private volatile int moonsAsked;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        friend = platform.players.join("Friend");
        platform.deniedNodesFor.put(friend.id(), List.of("settings", "admin"));
        ControlCoreApi.get()
                .playerActs()
                .guard(
                        MOONS,
                        new PlayerGuard() {
                            @Override
                            public Boolean mayAct(PlayerId player, PlayerAct act) {
                                moonsAsked++;
                                if (moonsThrow) {
                                    throw new IllegalStateException("broken");
                                }
                                return !moonsStops;
                            }

                            @Override
                            public Optional<String> reason(PlayerId player, PlayerAct act) {
                                if (moonsReasonThrows) {
                                    throw new IllegalStateException("broken");
                                }
                                return Optional.empty();
                            }
                        },
                        Set.of());
        ControlCoreApi.get().playerActs().guard(STARS, (player, act) -> true, Set.of());
    }

    private List<HealthApi.Line> failing() {
        return ControlCoreApi.get().health().sections().stream()
                .flatMap(section -> section.lines().stream())
                .filter(line -> line.value().contains("player check"))
                .toList();
    }

    @Test
    void aGuardThatFailsIsNamedAsAWarning() {
        moonsThrow = true;
        ControlCoreApi.get().playerActs().may(friend.id(), PlayerAct.COMMAND);

        assertThat(failing()).singleElement().satisfies(line -> {
            assertThat(line.warning()).isTrue();
            assertThat(line.label()).isNotBlank();
            assertThat(line.value()).contains(MOONS).doesNotContain(STARS);
        });
    }

    @Test
    void nobodyIsNamedWhileEveryGuardWorks() {
        ControlCoreApi.get().playerActs().may(friend.id(), PlayerAct.COMMAND);

        assertThat(failing()).isEmpty();
    }

    @Test
    void aGuardThatWorksAgainIsNoLongerNamed() {
        moonsThrow = true;
        ControlCoreApi.get().playerActs().may(friend.id(), PlayerAct.COMMAND);
        moonsThrow = false;
        ControlCoreApi.get().playerActs().may(friend.id(), PlayerAct.COMMAND);

        assertThat(failing()).isEmpty();
    }

    @Test
    void aReasonThatFailsNamesTheModToo() {
        moonsReasonThrows = true;
        moonsStops = true;
        platform.players.join("Bob");
        platform.commands.run("cc-msg", friend, java.util.Map.of("player", "Bob", "text", "hi"));

        assertThat(failing())
                .singleElement()
                .satisfies(line -> assertThat(line.value()).contains(MOONS));
    }

    @Test
    void anIgnoredModIsNotAskedAndNotNamed() {
        moonsThrow = true;
        ControlCoreApi.get().playerActs().may(friend.id(), PlayerAct.COMMAND);
        assertThat(ControlCoreApi.get()
                        .settings()
                        .write(SettingId.of("controlcore:player-checks-ignored-mods"), Optional.empty(), MOONS)
                        .isSuccess())
                .isTrue();
        int before = moonsAsked;

        ControlCoreApi.get().playerActs().may(friend.id(), PlayerAct.COMMAND);

        assertThat(moonsAsked).isEqualTo(before);
        assertThat(failing()).isEmpty();
    }

    @Test
    void aModWithTwoFailingGuardsIsNamedOnce() {
        ControlCoreApi.get()
                .playerActs()
                .guard(
                        MOONS,
                        (player, act) -> {
                            throw new IllegalStateException("broken");
                        },
                        Set.of());
        moonsThrow = true;
        ControlCoreApi.get().playerActs().may(friend.id(), PlayerAct.COMMAND);

        assertThat(failing()).hasSize(1);
    }

    @Test
    void aGuardThatWasRemovedIsNoLongerNamed() {
        var again = ControlCoreApi.get()
                .playerActs()
                .guard(
                        "acme:clouds",
                        (player, act) -> {
                            throw new IllegalStateException("broken");
                        },
                        Set.of());
        ControlCoreApi.get().playerActs().may(friend.id(), PlayerAct.COMMAND);
        assertThat(failing())
                .singleElement()
                .satisfies(line -> assertThat(line.value()).contains("acme:clouds"));

        again.close();

        assertThat(failing()).isEmpty();
    }
}
