package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.PlayerMovementApi;
import net.ofatech.controlcore.api.PlayerMovementApi.Stat;
import net.ofatech.controlcore.domain.event.PlayerEnteredWorld;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.ports.game.PlayerTuning.Tuning;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Speed and jump: only ControlCore writes them, mods add factors on top of the admin's value (CC-803, decision 13). */
class PlayerMovementRuntimeTest extends RuntimeTestBase {

    private static final String MOONS = "acme:moons";
    private static final String STARS = "acme:stars";

    private PlayerInfo admin;
    private PlayerInfo ana;
    private PlayerMovementApi movement;
    private ModInfo moons;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        ana = platform.players.join("Ana");
        for (PlayerInfo player : List.of(admin, ana)) {
            platform.connectedPublisher.publish(new PlayerJoined(player));
            platform.tuning.worlds.put(player.id(), "default");
        }
        moons = platform.modCatalog.add(MOONS, false);
        platform.modCatalog.add(STARS, false);
        movement = ControlCoreApi.get().playerMovement();
        waitsOver();
    }

    private void waitsOver() {
        for (int round = 0; round < 4; round++) {
            platform.scheduler.entries.stream()
                    .filter(entry -> !entry.cancelled && entry.period == null)
                    .toList()
                    .forEach(entry -> {
                        entry.cancelled = true;
                        entry.work.run();
                    });
        }
    }

    private void worldsTick() {
        platform.scheduler.entries.stream()
                .filter(entry -> !entry.cancelled && Duration.ofSeconds(10).equals(entry.period))
                .toList()
                .forEach(entry -> entry.work.run());
    }

    private void holdTick() {
        platform.scheduler.entries.stream()
                .filter(entry -> !entry.cancelled && Duration.ofSeconds(1).equals(entry.period))
                .toList()
                .forEach(entry -> entry.work.run());
    }

    private Tuning applied(PlayerInfo player) {
        return platform.tuning.applied.get(player.id());
    }

    private void adminSets(String id, String value) {
        platform.commands.run("cc-set", admin, Map.of("id", id, "value", value));
    }

    private void freeze(boolean on) {
        platform.commands.run(COMMAND, admin, Map.of());
        assertThat(platform.controlPanel
                        .lastContent
                        .players()
                        .orElseThrow()
                        .freeze("Ana", on)
                        .join()
                        .isSuccess())
                .isTrue();
    }

    @Test
    void movementIsLeftAloneWhileNobodyAskedForIt() {
        assertThat(applied(ana).movement()).isFalse();
        adminSets("controlcore:player-speed", "100");
        movement.refresh(ana.id());
        worldsTick();

        assertThat(applied(ana).movement()).as("no write at 100 percent").isFalse();
    }

    @Test
    void anAdminValueIsWritten() {
        adminSets("controlcore:player-speed", "150");

        assertThat(applied(ana).movement()).isTrue();
        assertThat(applied(ana).speedRatio()).isEqualTo(1.5);
        assertThat(applied(ana).jumpRatio()).isEqualTo(1.0);
    }

    private List<String> shownFor(PlayerInfo viewer, PlayerInfo about) {
        platform.commands.run(COMMAND, viewer, Map.of());
        return platform.controlPanel
                .lastContent
                .players()
                .orElseThrow()
                .profile(about.id().value().toString())
                .join()
                .value()
                .notes();
    }

    @Test
    void thePlayersDetailShowsOneLinePerStatWithTheAdminsPercentTheFactorsAndWhatResults() {
        adminSets("controlcore:player-speed", "150");
        movement.set(MOONS, "acme:slow-field", ana.id(), Stat.SPEED, 0.5);

        assertThat(shownFor(admin, ana))
                .anyMatch(line -> line.contains("Speed")
                        && line.contains("150%")
                        && line.contains("x 0.5")
                        && line.contains(MOONS)
                        && line.contains("acme:slow-field")
                        && line.contains("= 75%"))
                .anyMatch(line -> line.contains("Jump") && line.contains("100%") && line.contains("= 100%"));
    }

    @Test
    void aFrozenPlayerShowsZeroForBoth() {
        freeze(true);

        assertThat(shownFor(admin, ana))
                .anyMatch(line -> line.contains("Speed") && line.contains("frozen") && line.contains("0%"))
                .anyMatch(line -> line.contains("Jump") && line.contains("frozen") && line.contains("0%"));
    }

    @Test
    void theMovementCommandPrintsTheSameLinesToAnAdminOnly() {
        movement.set(MOONS, "acme:slow-field", ana.id(), Stat.JUMP, 2.0);

        assertThat(movementCommand(admin, "Ana"))
                .contains("Jump")
                .contains("x 2")
                .contains("acme:slow-field")
                .contains("= 200%");
        platform.deniedNodesFor.put(ana.id(), List.of("settings", "admin", "players"));
        assertThat(movementCommand(ana, "Ana"))
                .as("a player who is not an admin is told no and sees no numbers")
                .startsWith("refused")
                .doesNotContain("acme:slow-field");
    }

    @Test
    void theMovementCommandNeedsAPlayerAndAnOfflinePlayerHasNoMovementToShow() {
        platform.players.leave(ana);

        assertThat(movementCommand(admin, " ")).startsWith("refused");
        assertThat(movementCommand(admin, "Nobody")).startsWith("refused");
        assertThat(movementCommand(admin, "Ana")).startsWith("refused").doesNotContain("Speed");
    }

    private String movementCommand(PlayerInfo who, String player) {
        return platform.commands
                .run("cc-movement", who, Map.of("player", player))
                .fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
    }

    @Test
    void anOldHandleDoesNothingOnceItsFactorWasReplacedAndTheNewestHandleStillRemovesIt() {
        var first = movement.set(MOONS, "acme:field", ana.id(), Stat.SPEED, 0.5).value();
        var second =
                movement.set(MOONS, "acme:field", ana.id(), Stat.SPEED, 0.25).value();

        first.close();

        assertThat(movement.list(ana.id()))
                .as("leaving one of two overlapping fields keeps the newer factor")
                .extracting(PlayerMovementApi.Multiplier::factor)
                .containsExactly(0.25);
        assertThat(applied(ana).speedRatio()).isEqualTo(0.25);

        second.close();
        assertThat(movement.list(ana.id())).isEmpty();
        assertThat(applied(ana).speedRatio()).isEqualTo(1.0);
    }

    @Test
    void aHandleClosedTwiceOrAfterRemoveAndAddAgainDoesNothingTheSecondTime() {
        var first = movement.set(MOONS, "acme:field", ana.id(), Stat.SPEED, 0.5).value();
        first.close();
        movement.set(MOONS, "acme:field", ana.id(), Stat.SPEED, 0.25);

        first.close();

        assertThat(movement.list(ana.id())).hasSize(1);
    }

    @Test
    void anAdminJumpValueIsWritten() {
        adminSets("controlcore:player-jump", "150");

        assertThat(applied(ana).movement()).isTrue();
        assertThat(applied(ana).jumpRatio()).isEqualTo(1.5);
        assertThat(applied(ana).speedRatio()).isEqualTo(1.0);
    }

    @Test
    void aPlayerWhoWasPutBackAndLeftIsNotWrittenAtTheNextJoin() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);
        platform.players.leave(ana);
        platform.connectedPublisher.publish(new PlayerLeft(ana));
        int calls = platform.tuning.callsFor(ana.id());

        PlayerInfo back = platform.players.join("Ana");
        platform.connectedPublisher.publish(new PlayerEnteredWorld(back, "default"));
        waitsOver();

        assertThat(platform.tuning.callsFor(ana.id()))
                .as("nothing is managed any more: the first write after a join is not a put back")
                .isEqualTo(calls + 1);
        assertThat(platform.tuning.applied.get(ana.id()).movement()).isFalse();
    }

    @Test
    void aFactorIsMultipliedOnTopOfTheAdminValue() {
        adminSets("controlcore:player-speed", "150");

        assertThat(movement.set(MOONS, "acme:slow", ana.id(), Stat.SPEED, 0.5).isSuccess())
                .isTrue();

        assertThat(applied(ana).speedRatio()).isCloseTo(0.75, within(1e-9));
        assertThat(applied(ana).jumpRatio()).isEqualTo(1.0);
        PlayerMovementApi.Effective speed = movement.effective(ana.id(), Stat.SPEED);
        assertThat(speed.adminPercent()).isEqualTo(150);
        assertThat(speed.ratio()).isCloseTo(0.75, within(1e-9));
        assertThat(speed.frozen()).isFalse();
        assertThat(speed.multipliers()).hasSize(1);
    }

    @Test
    void aFactorOnJumpDoesNotChangeSpeed() {
        movement.set(MOONS, "acme:high", ana.id(), Stat.JUMP, 1.5);

        assertThat(applied(ana).jumpRatio()).isEqualTo(1.5);
        assertThat(applied(ana).speedRatio()).isEqualTo(1.0);
    }

    @Test
    void factorsOfTwoModsMultiply() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 1.2);
        movement.set(STARS, "acme:b", ana.id(), Stat.SPEED, 0.5);

        assertThat(applied(ana).speedRatio()).isCloseTo(0.6, within(1e-9));
        assertThat(movement.list(ana.id()))
                .extracting(PlayerMovementApi.Multiplier::modId)
                .containsExactly(MOONS, STARS);
    }

    @Test
    void theSameKeyReplacesInsteadOfMultiplyingTwice() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.25);

        assertThat(movement.list(ana.id())).hasSize(1);
        assertThat(applied(ana).speedRatio()).isEqualTo(0.25);
    }

    @Test
    void theLastFactorGoneIsPutBackOnceAndThenLeftAlone() {
        var handle = movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5).value();
        assertThat(applied(ana).movement()).isTrue();

        handle.close();

        assertThat(applied(ana).movement()).as("put back to the default once").isTrue();
        assertThat(applied(ana).speedRatio()).isEqualTo(1.0);
        movement.refresh(ana.id());
        assertThat(applied(ana).movement()).as("then left alone").isFalse();
    }

    @Test
    void aFactorOfZeroIsAcceptedAndGivesZero() {
        assertThat(movement.set(MOONS, "acme:root", ana.id(), Stat.SPEED, 0).isSuccess())
                .isTrue();

        assertThat(applied(ana).speedRatio()).isEqualTo(0.0);
        assertThat(applied(ana).movement()).isTrue();
    }

    @Test
    void theLowClampOfTenPercentIsTheAdminsOwnAndNotTheProducts() {
        movement.set(MOONS, "acme:slow", ana.id(), Stat.SPEED, 0.05);

        assertThat(applied(ana).speedRatio()).isCloseTo(0.05, within(1e-9));
    }

    @Test
    void theResultIsCutAtFiveHundredPercent() {
        adminSets("controlcore:player-speed", "500");

        movement.set(MOONS, "acme:fast", ana.id(), Stat.SPEED, 5.0);

        assertThat(applied(ana).speedRatio()).isEqualTo(5.0);
        assertThat(movement.effective(ana.id(), Stat.SPEED).ratio()).isEqualTo(5.0);
    }

    @Test
    void aWorldOverrideBeatsTheServerValueAsBefore() {
        adminSets("controlcore:player-speed", "150");
        adminSets("world:default.speed-percent", "250");

        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);

        assertThat(applied(ana).speedRatio()).isCloseTo(1.25, within(1e-9));
        assertThat(movement.effective(ana.id(), Stat.SPEED).adminPercent()).isEqualTo(250);
    }

    @Test
    void aFactorOutsideZeroToFiveIsRefusedAndTheOldOneStays() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);

        for (double bad : new double[] {-0.1, 5.1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            var result = movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, bad);
            assertThat(result.isSuccess()).as("factor " + bad).isFalse();
            assertThat(result.error().code()).isEqualTo("Movement.BadFactor");
        }
        assertThat(applied(ana).speedRatio()).isEqualTo(0.5);
        assertThat(movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 5.0).isSuccess())
                .isTrue();
    }

    @Test
    void aBadNameIsRefused() {
        for (String bad : new String[] {"", " ", "x".repeat(41), "a\nb", "a\u0000b"}) {
            var result = movement.set(MOONS, bad, ana.id(), Stat.SPEED, 0.5);
            assertThat(result.isSuccess()).as("name '" + bad + "'").isFalse();
            assertThat(result.error().code()).isEqualTo("Movement.BadName");
        }
        assertThat(movement.set(MOONS, "x".repeat(40), ana.id(), Stat.SPEED, 0.5)
                        .isSuccess())
                .isTrue();
    }

    @Test
    void theSeventeenthFactorOfOnePlayerAndStatIsRefusedButAReplaceIsNot() {
        for (int index = 0; index < 16; index++) {
            assertThat(movement.set(MOONS, "acme:f" + index, ana.id(), Stat.SPEED, 1.0)
                            .isSuccess())
                    .isTrue();
        }

        var seventeenth = movement.set(MOONS, "acme:f16", ana.id(), Stat.SPEED, 1.0);
        assertThat(seventeenth.error().code()).isEqualTo("Movement.TooMany");
        assertThat(movement.set(MOONS, "acme:f3", ana.id(), Stat.SPEED, 0.9).isSuccess())
                .isTrue();
        assertThat(movement.set(MOONS, "acme:f16", ana.id(), Stat.JUMP, 1.0).isSuccess())
                .as("the limit is per stat")
                .isTrue();
    }

    @Test
    void aPlayerWhoIsNotOnlineAndAModThatIsNotRunningAreRefused() {
        var offline = movement.set(MOONS, "acme:a", PlayerId.of(java.util.UUID.randomUUID()), Stat.SPEED, 0.5);
        var stopped = movement.set("acme:nobody", "acme:a", ana.id(), Stat.SPEED, 0.5);

        assertThat(offline.error().code()).isEqualTo("Movement.NotOnline");
        assertThat(stopped.error().code()).isEqualTo("Movement.ModNotRunning");
    }

    @Test
    void aFrozenPlayerIsZeroWhateverTheFactorsAre() {
        movement.set(MOONS, "acme:fast", ana.id(), Stat.SPEED, 5.0);
        movement.set(MOONS, "acme:high", ana.id(), Stat.JUMP, 5.0);

        freeze(true);

        assertThat(applied(ana).speedRatio()).isEqualTo(0.0);
        assertThat(applied(ana).jumpRatio()).isEqualTo(0.0);
        assertThat(movement.effective(ana.id(), Stat.SPEED).frozen()).isTrue();
        assertThat(movement.effective(ana.id(), Stat.SPEED).ratio()).isEqualTo(0.0);

        movement.set(MOONS, "acme:fast", ana.id(), Stat.SPEED, 2.0);
        assertThat(applied(ana).speedRatio()).as("a factor does not un-freeze").isEqualTo(0.0);
    }

    @Test
    void unfreezingGoesToTheComputedValueNotToWhatWasBefore() {
        freeze(true);
        movement.set(MOONS, "acme:fast", ana.id(), Stat.SPEED, 2.0);

        freeze(false);

        assertThat(applied(ana).speedRatio()).isEqualTo(2.0);
        assertThat(applied(ana).jumpRatio()).isEqualTo(1.0);
    }

    @Test
    void unfreezingAPlayerWithNothingElseLeavesMovementAloneAfterOnePutBack() {
        freeze(true);
        freeze(false);

        assertThat(applied(ana).movement()).as("put back once").isTrue();
        assertThat(applied(ana).speedRatio()).isEqualTo(1.0);
        int calls = platform.tuning.callsFor(ana.id());
        worldsTick();
        assertThat(platform.tuning.callsFor(ana.id()))
                .as("nothing written any more")
                .isEqualTo(calls);
    }

    @Test
    void aFreezeHoldWritesZeroAgainEverySecondSoAResetByTheGameIsNotWaitedOutForTenSeconds() {
        freeze(true);
        int before = platform.tuning.callsFor(ana.id());

        holdTick();

        assertThat(platform.tuning.callsFor(ana.id())).isGreaterThan(before);
        assertThat(applied(ana).speedRatio()).isEqualTo(0.0);
        assertThat(applied(ana).jumpRatio()).isEqualTo(0.0);
    }

    @Test
    void aPlayerWhoLeavesLosesTheirFactorsAndIsNotWrittenAgain() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);

        platform.players.leave(ana);
        platform.connectedPublisher.publish(new PlayerLeft(ana));

        assertThat(movement.list(ana.id())).isEmpty();
        int calls = platform.tuning.callsFor(ana.id());
        worldsTick();
        assertThat(platform.tuning.callsFor(ana.id())).isEqualTo(calls);
    }

    @Test
    void aWorldChangeKeepsTheFactorsAndWritesAgain() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);
        int before = platform.tuning.callsFor(ana.id());

        platform.connectedPublisher.publish(new PlayerEnteredWorld(ana, "nether"));
        waitsOver();

        assertThat(platform.tuning.callsFor(ana.id())).isGreaterThan(before);
        assertThat(applied(ana).speedRatio()).isEqualTo(0.5);
        assertThat(movement.list(ana.id())).hasSize(1);
    }

    @Test
    void aModNotRunningAtTwoTicksInARowLosesItsFactorsAndThePlayersAreTunedAtOnce() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);
        movement.set(STARS, "acme:b", ana.id(), Stat.SPEED, 0.5);
        platform.modCatalog.mods.remove(moons);

        worldsTick();
        assertThat(movement.list(ana.id())).as("one tick is not enough").hasSize(2);
        worldsTick();

        assertThat(movement.list(ana.id()))
                .extracting(PlayerMovementApi.Multiplier::modId)
                .containsExactly(STARS);
        assertThat(applied(ana).speedRatio()).isEqualTo(0.5);
        assertThat(platform.log.contains("acme:moons")).isTrue();
    }

    @Test
    void aReloadThatIsBackBeforeTheSecondTickKeepsTheFactors() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);
        platform.modCatalog.mods.remove(moons);

        worldsTick();
        platform.modCatalog.mods.add(moons);
        worldsTick();
        platform.modCatalog.mods.remove(moons);
        worldsTick();

        assertThat(movement.list(ana.id()))
                .as("a missed tick in between starts the count again")
                .hasSize(1);
    }

    @Test
    void aManagedPlayerIsWrittenAgainOnEveryTickAndAnUnmanagedOneIsNot() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);
        int managed = platform.tuning.callsFor(ana.id());
        int unmanaged = platform.tuning.callsFor(admin.id());

        worldsTick();

        assertThat(platform.tuning.callsFor(ana.id())).isGreaterThan(managed);
        assertThat(platform.tuning.callsFor(admin.id())).isEqualTo(unmanaged);
    }

    @Test
    void refreshWritesAgainAtOnce() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);
        int before = platform.tuning.callsFor(ana.id());

        movement.refresh(ana.id());

        assertThat(platform.tuning.callsFor(ana.id())).isGreaterThan(before);
    }

    @Test
    void removeAndRemoveAllSayHowManyWentAway() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);
        movement.set(MOONS, "acme:b", ana.id(), Stat.JUMP, 0.5);
        movement.set(STARS, "acme:c", ana.id(), Stat.SPEED, 0.5);

        assertThat(movement.remove(MOONS, "acme:a", ana.id(), Stat.SPEED)).isTrue();
        assertThat(movement.remove(MOONS, "acme:a", ana.id(), Stat.SPEED)).isFalse();
        assertThat(movement.removeAll(MOONS, ana.id())).isEqualTo(1);
        assertThat(movement.list(ana.id()))
                .extracting(PlayerMovementApi.Multiplier::modId)
                .containsExactly(STARS);
    }

    @Test
    void theRestrictedViewReadsAboutThePlayerButCannotWrite() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);
        PlayerMovementApi asAna = movement.actingFor(ana.id());
        PlayerMovementApi asAdmin = movement.actingFor(admin.id());

        assertThat(asAna.list(ana.id())).hasSize(1);
        assertThat(asAna.effective(ana.id(), Stat.SPEED).ratio()).isEqualTo(0.5);
        assertThatThrownBy(() -> asAna.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 1.0))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> asAna.remove(MOONS, "acme:a", ana.id(), Stat.SPEED))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> asAna.removeAll(MOONS, ana.id())).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> asAna.refresh(ana.id())).isInstanceOf(UnsupportedOperationException.class);
        assertThat(movement.list(ana.id())).hasSize(1);
        assertThat(asAdmin.list(ana.id())).as("an admin reads about others").hasSize(1);
    }

    @Test
    void aPlayerWhoIsNotAnAdminSeesNothingAboutOthers() {
        movement.set(MOONS, "acme:a", ana.id(), Stat.SPEED, 0.5);
        PlayerInfo bob = platform.players.join("Bob");
        platform.deniedNodesFor.put(bob.id(), List.of("settings", "admin"));
        PlayerMovementApi asBob = movement.actingFor(bob.id());

        assertThat(asBob.list(ana.id())).isEmpty();
        assertThat(asBob.effective(ana.id(), Stat.SPEED).multipliers()).isEmpty();
        assertThat(asBob.effective(ana.id(), Stat.SPEED).ratio()).isEqualTo(1.0);
    }
}
