package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.ofatech.controlcore.api.ClaimFriends;
import net.ofatech.controlcore.api.ClaimsApi;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.Link;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.api.PlayerActsApi;
import net.ofatech.controlcore.api.PlayerGuard;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Part 1 of "may this player act?": claim trust, the guards, and the question before a stop. */
class PlayerActsClaimsRuntimeTest extends RuntimeTestBase {

    private static final String WORLD = "default";
    private static final ChunkSpot HOME = new ChunkSpot(WORLD, 0, 0);
    private static final String MOONS = "acme:moons";

    private PlayerInfo admin;
    private PlayerInfo owner;
    private PlayerInfo friend;
    private PlayerInfo stranger;
    private ClaimsApi claims;
    private PlayerActsApi acts;
    private ModRuntime next;
    private Claim home;

    /** A mod's guard that stops the players it is told to, and counts how often it was asked. */
    private static final class Mod implements PlayerGuard {
        final Map<PlayerId, Set<PlayerAct>> stops = new ConcurrentHashMap<>();
        final AtomicInteger asked = new AtomicInteger();
        final AtomicInteger askedAboutReason = new AtomicInteger();
        volatile boolean throwing;
        volatile boolean answeringNull;
        volatile String reason;
        volatile Object lockHeldByGuard;

        void stop(PlayerInfo player, PlayerAct... acts) {
            stops.put(player.id(), Set.of(acts));
        }

        void release(PlayerInfo player) {
            stops.remove(player.id());
        }

        @Override
        public Boolean mayAct(PlayerId player, PlayerAct act) {
            asked.incrementAndGet();
            if (lockHeldByGuard != null && Thread.holdsLock(lockHeldByGuard)) {
                throw new AssertionError("A guard was asked with the claim lock held");
            }
            if (throwing) {
                throw new IllegalStateException("broken moon");
            }
            if (answeringNull) {
                return null;
            }
            return !stops.getOrDefault(player, Set.of()).contains(act);
        }

        @Override
        public Optional<String> reason(PlayerId player, PlayerAct act) {
            askedAboutReason.incrementAndGet();
            return Optional.ofNullable(reason);
        }
    }

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        owner = normal("Owner");
        friend = normal("Friend");
        stranger = normal("Stranger");
        claims = ControlCoreApi.get().claims();
        acts = ControlCoreApi.get().playerActs();
        home = claims.create(owner.id(), "Home", HOME).value();
    }

    @AfterEach
    void stopTheSecond() {
        if (next != null) {
            next.shutdown();
        }
    }

    @Test
    void aTrustedPlayerWhoIsStoppedIsAStrangerUntilReleased() {
        Mod mod = guard(MOONS);
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        rights(friend, true, true);

        mod.stop(friend, PlayerAct.CLAIM_TRUST);
        rights(friend, false, false);

        mod.release(friend);
        rights(friend, true, true);
    }

    @Test
    void aTrustedPlayerWithUseTrustOnlyIsStoppedFromUsingToo() {
        Mod mod = guard(MOONS);
        ok(claims.trust(home.id(), friend.id(), Trust.USE));
        mod.stop(friend, PlayerAct.CLAIM_TRUST);

        rights(friend, false, false);
    }

    @Test
    void aFriendOfAnotherModIsStoppedToo() {
        Mod mod = guard(MOONS);
        friendLink();
        rights(friend, true, true);

        mod.stop(friend, PlayerAct.CLAIM_TRUST);

        rights(friend, false, false);
    }

    @Test
    void ownClaimOpenToUseAndFreeLandStayWhileStopped() {
        Mod mod = guard(MOONS);
        mod.stop(owner, PlayerAct.CLAIM_TRUST);
        mod.stop(stranger, PlayerAct.CLAIM_TRUST);

        rights(owner, true, true);
        ok(claims.setOpenToUse(home.id(), true));
        rights(stranger, false, true);
        assertThat(claims.mayBuild(stranger.id(), WORLD, 100, 100)).isTrue();
        assertThat(claims.mayUse(stranger.id(), WORLD, 100, 100)).isTrue();
        assertThat(mod.asked).as("nothing here depends on the guard").hasValue(0);
    }

    @Test
    void theGuardIsAskedOnlyWhereTrustWouldSayYes() {
        Mod mod = guard(MOONS);
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));

        rights(stranger, false, false);
        rights(owner, true, true);
        assertThat(claims.mayBuild(stranger.id(), WORLD, 100, 100)).isTrue();
        assertThat(mod.asked).as("strangers, owners and free land cost nothing").hasValue(0);

        rights(friend, true, true);
        assertThat(mod.asked).as("one call per question for the trusted friend").hasValue(2);
    }

    @Test
    void aMachineOfAStoppedPlayerKeepsRunning() {
        Mod mod = guard(MOONS);
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        mod.stop(owner, PlayerAct.CLAIM_TRUST);
        mod.stop(friend, PlayerAct.CLAIM_TRUST);

        assertThat(claims.mayBuildWithoutAdminMode(owner.id(), WORLD, 5, 5)).isTrue();
        assertThat(claims.mayBuildWithoutAdminMode(friend.id(), WORLD, 5, 5)).isTrue();
        assertThat(claims.mayBuild(friend.id(), WORLD, 5, 5)).isFalse();
        assertThat(mod.asked).as("only the player's own question asks").hasValue(1);
    }

    @Test
    void oneGuardThatSaysNoStopsAndClosingItLeavesTheOther() {
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        Mod ghosts = new Mod();
        Mod moons = new Mod();
        Subscription first = acts.guard("acme:ghosts", ghosts, Set.of());
        acts.guard(MOONS, moons, Set.of());
        rights(friend, true, true);

        moons.stop(friend, PlayerAct.CLAIM_TRUST);
        rights(friend, false, false);
        ghosts.stop(friend, PlayerAct.CLAIM_TRUST);
        first.close();
        rights(friend, false, false);
        moons.release(friend);
        rights(friend, true, true);
    }

    @Test
    void aBrokenGuardStopsTheTrustAndLogsOncePerMod() {
        Mod mod = guard(MOONS);
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        mod.throwing = true;

        rights(friend, false, false);
        rights(friend, false, false);
        rights(owner, true, true);
        rights(stranger, false, false);

        assertThat(platform.log.lines.stream().filter(line -> line.contains(MOONS) && line.contains("mayAct")))
                .hasSize(1);
        mod.throwing = false;
        mod.answeringNull = true;
        rights(friend, false, false);
        mod.answeringNull = false;
        rights(friend, true, true);
    }

    @Test
    void aBrokenGuardNeverLocksAnybodyOutOfTheOtherActs() {
        Mod mod = guard(MOONS);
        mod.throwing = true;

        for (PlayerAct act : List.of(PlayerAct.COMMAND, PlayerAct.TRAVEL, PlayerAct.MESSAGE)) {
            assertThat(acts.may(friend.id(), act))
                    .as("a throwing guard does not stop " + act)
                    .isTrue();
        }
        mod.throwing = false;
        mod.answeringNull = true;
        for (PlayerAct act : List.of(PlayerAct.COMMAND, PlayerAct.TRAVEL, PlayerAct.MESSAGE)) {
            assertThat(acts.may(friend.id(), act))
                    .as("a null answer does not stop " + act)
                    .isTrue();
        }
        assertThat(acts.may(friend.id(), PlayerAct.CLAIM_TRUST))
                .as("but the trust, which protects land, is stopped")
                .isFalse();
    }

    @Test
    void anAdminWithAdminModeOnIsNeverAskedAndOffIsStoppedLikeAnyone() {
        Mod mod = guard(MOONS);
        ok(claims.trust(home.id(), admin.id(), Trust.BUILD));
        mod.stop(admin, PlayerAct.CLAIM_TRUST);

        rights(admin, false, false);
        ok(claims.actingFor(admin.id()).setAdminMode(admin.id(), true));
        int before = mod.asked.get();
        rights(admin, true, true);
        assertThat(mod.asked).hasValue(before);
    }

    @Test
    void stoppingOneActLeavesTheTrustAlone() {
        Mod mod = guard(MOONS);
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        mod.stop(friend, PlayerAct.COMMAND, PlayerAct.TRAVEL, PlayerAct.MESSAGE);

        rights(friend, true, true);
    }

    @Test
    void theGuardIsAskedWithNoLockHeld() {
        Mod mod = guard(MOONS);
        mod.lockHeldByGuard = service(net.ofatech.controlcore.application.claims.ClaimService.class);
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        mod.stop(friend, PlayerAct.CLAIM_TRUST);

        rights(friend, false, false);
        assertThat(platform.log.lines.stream().filter(line -> line.contains("lock held")))
                .isEmpty();
        assertThat(mod.asked.get()).isPositive();
    }

    @Test
    void theIgnoredModsSettingSwitchesOneGuardOff() {
        Mod moons = guard(MOONS);
        Mod ghosts = new Mod();
        acts.guard("acme:ghosts", ghosts, Set.of());
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        moons.stop(friend, PlayerAct.CLAIM_TRUST);
        ghosts.stop(friend, PlayerAct.CLAIM_TRUST);
        rights(friend, false, false);

        set("player-checks-ignored-mods", "ACME:Moons");
        rights(friend, false, false);
        ghosts.release(friend);
        int before = moons.asked.get();
        rights(friend, true, true);
        assertThat(moons.asked).as("an ignored guard is not asked").hasValue(before);
    }

    @Test
    void theClaimRefusalCarriesTheGuardsReasonOnlyWhenTheGuardCausedIt() {
        Mod mod = guard(MOONS);
        mod.reason = "You are a ghost.\nGo back.";
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        mod.stop(friend, PlayerAct.CLAIM_TRUST);

        assertThat(platform.land.rules.mayUse(friend.id(), HOME)).isFalse();
        assertThat(platform.messenger.textsTo(friend.id()))
                .singleElement()
                .asString()
                .contains("belongs to Owner")
                .contains("You are a ghost. Go back.");

        assertThat(platform.land.rules.mayUse(stranger.id(), HOME)).isFalse();
        assertThat(platform.messenger.textsTo(stranger.id()))
                .singleElement()
                .asString()
                .doesNotContain("ghost");
    }

    @Test
    void mayUseWithoutTrustIsWhatTrustWouldNotGive() {
        Mod mod = guard(MOONS);
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));

        assertThat(claims.mayUse(friend.id(), WORLD, 5, 5)).isTrue();
        int before = mod.asked.get();
        assertThat(claims.mayUseWithoutTrust(friend.id(), WORLD, 5, 5)).isFalse();
        assertThat(claims.mayUseWithoutTrust(owner.id(), WORLD, 5, 5)).isTrue();
        assertThat(claims.mayUseWithoutTrust(stranger.id(), WORLD, 5, 5)).isFalse();
        assertThat(claims.mayUseWithoutTrust(stranger.id(), WORLD, 100, 100)).isTrue();
        ok(claims.setOpenToUse(home.id(), true));
        assertThat(claims.mayUseWithoutTrust(stranger.id(), WORLD, 5, 5)).isTrue();
        assertThat(mod.asked).as("it asks no guard").hasValue(before);
    }

    @Test
    void mayUseWithoutTrustSaysNoToAFriendOfAnotherModAndYesToAnAdminWithAdminModeOn() {
        friendLink();
        assertThat(claims.mayUse(friend.id(), WORLD, 5, 5)).isTrue();
        assertThat(claims.mayUseWithoutTrust(friend.id(), WORLD, 5, 5)).isFalse();

        assertThat(claims.mayUseWithoutTrust(admin.id(), WORLD, 5, 5)).isFalse();
        ok(claims.actingFor(admin.id()).setAdminMode(admin.id(), true));
        assertThat(claims.mayUseWithoutTrust(admin.id(), WORLD, 5, 5)).isTrue();
    }

    @Test
    void mayUseWithoutTrustIsAskedByWhoMayAskAboutAPlayer() {
        ClaimsApi asStranger = claims.actingFor(stranger.id());

        assertThat(asStranger.mayUseWithoutTrust(owner.id(), WORLD, 5, 5)).isFalse();
        assertThat(asStranger.mayUseWithoutTrust(stranger.id(), WORLD, 100, 100))
                .isTrue();
        assertThat(claims.actingFor(admin.id()).mayUseWithoutTrust(owner.id(), WORLD, 5, 5))
                .isTrue();
    }

    @Test
    void mayUseWithoutTrustWhileNothingIsReadableIsWhatMayUseSays() {
        platform.lockedFiles.add(platform.claimFile.getFileName().toString());
        platform.lockedFiles.add(copy().getFileName().toString());
        restart();

        assertThat(claims.problem()).contains(ClaimsApi.Problem.NOTHING_READABLE);
        assertThat(claims.mayUseWithoutTrust(stranger.id(), WORLD, 5, 5))
                .isEqualTo(claims.mayUse(stranger.id(), WORLD, 5, 5));
        assertThat(claims.mayUseWithoutTrust(stranger.id(), WORLD, 5, 5)).isTrue();
    }

    @Test
    void mayAnswersForTheClaimTrustWithTheAdminExemption() {
        Mod mod = guard(MOONS);
        mod.stop(friend, PlayerAct.CLAIM_TRUST);
        mod.stop(admin, PlayerAct.CLAIM_TRUST, PlayerAct.COMMAND, PlayerAct.TRAVEL, PlayerAct.MESSAGE);

        assertThat(acts.may(friend.id(), PlayerAct.CLAIM_TRUST)).isFalse();
        assertThat(acts.may(friend.id(), PlayerAct.COMMAND)).isTrue();
        assertThat(acts.may(stranger.id(), PlayerAct.CLAIM_TRUST)).isTrue();
        assertThat(acts.may(admin.id(), PlayerAct.CLAIM_TRUST)).isFalse();
        ok(claims.actingFor(admin.id()).setAdminMode(admin.id(), true));
        assertThat(acts.may(admin.id(), PlayerAct.CLAIM_TRUST)).isTrue();
        for (PlayerAct act : List.of(PlayerAct.COMMAND, PlayerAct.TRAVEL, PlayerAct.MESSAGE)) {
            assertThat(acts.may(admin.id(), act))
                    .as("an admin is never stopped from " + act)
                    .isTrue();
        }
    }

    @Test
    void aPlayerAsksOnlyAboutThemselvesAndCannotRegisterAGuard() {
        Mod mod = guard(MOONS);
        mod.stop(friend, PlayerAct.CLAIM_TRUST);
        PlayerActsApi asFriend = acts.actingFor(friend.id());

        assertThat(asFriend.may(friend.id(), PlayerAct.CLAIM_TRUST)).isFalse();
        assertThat(asFriend.may(stranger.id(), PlayerAct.CLAIM_TRUST)).isFalse();
        assertThat(acts.actingFor(admin.id()).may(stranger.id(), PlayerAct.CLAIM_TRUST))
                .isTrue();
        assertThatThrownBy(() -> asFriend.guard("acme:other", new Mod(), Set.of()))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private Mod guard(String modId) {
        Mod mod = new Mod();
        acts.guard(modId, mod, Set.of());
        return mod;
    }

    private void friendLink() {
        ControlCoreApi.get()
                .links()
                .register(new Link(
                        "helixcore:family",
                        Text.of("Family"),
                        Text.of("Family"),
                        List.of(),
                        context -> context.offer(
                                ClaimFriends.class,
                                0,
                                (of, player) ->
                                        player.equals(friend.id()) ? Optional.of(Trust.BUILD) : Optional.empty())));
        platform.connectedPublisher.publish(new ServerStarted());
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(player.id(), List.of("settings", "admin"));
        return player;
    }

    private void rights(PlayerInfo player, boolean build, boolean use) {
        PlayerId id = player.id();
        assertThat(claims.mayBuild(id, WORLD, 5, 5))
                .as(player.name() + " builds")
                .isEqualTo(build);
        assertThat(claims.mayUse(id, WORLD, 5, 5)).as(player.name() + " uses").isEqualTo(use);
    }

    private static void set(String key, String value) {
        ok(ControlCoreApi.get().settings().write(SettingId.of("controlcore:" + key), Optional.empty(), value));
    }

    private static void ok(Result<?> result) {
        assertThat(result.isSuccess())
                .as(() -> result.isFailure() ? result.error().code() : "ok")
                .isTrue();
    }

    private Path copy() {
        return platform.claimFile.resolveSibling(platform.claimFile.getFileName() + ".last-good");
    }

    private void restart() {
        runtime.shutdown();
        FakePlatform again = new FakePlatform();
        again.claimFile = platform.claimFile;
        again.lockedFiles.addAll(platform.lockedFiles);
        for (PlayerInfo player : List.of(admin, owner, friend, stranger)) {
            again.players.join(player.name());
        }
        again.deniedNodesFor.putAll(platform.deniedNodesFor);
        next = new ModRuntime(again, RuntimeTestBase.class.getClassLoader());
        next.setup();
        next.start();
        claims = ControlCoreApi.get().claims();
        acts = ControlCoreApi.get().playerActs();
    }
}
