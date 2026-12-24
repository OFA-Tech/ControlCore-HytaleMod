package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.ClaimsApi;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LandRulesRuntimeTest extends RuntimeTestBase {

    private static final ChunkSpot HOME = new ChunkSpot("default", 0, 0);
    private static final ChunkSpot FREE = new ChunkSpot("default", 1, 0);

    private PlayerInfo admin;
    private PlayerInfo owner;
    private PlayerInfo stranger;
    private ClaimsApi claims;
    private Claim home;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        owner = normal("Owner");
        stranger = normal("Stranger");
        claims = ControlCoreApi.get().claims();
        home = claims.create(owner.id(), "Home", HOME).value();
    }

    @Test
    void theHandFollowsTheClaim() {
        assertThat(changes(owner, HOME)).isTrue();
        assertThat(uses(owner)).isTrue();
        assertThat(changes(stranger, HOME)).isFalse();
        assertThat(uses(stranger)).isFalse();
        assertThat(changes(admin, HOME)).isFalse();

        claims.trust(home.id(), stranger.id(), Trust.USE);
        assertThat(changes(stranger, HOME)).isFalse();
        assertThat(uses(stranger)).isTrue();

        claims.trust(home.id(), stranger.id(), Trust.BUILD);
        assertThat(changes(stranger, HOME)).isTrue();

        claims.actingFor(admin.id()).setAdminMode(admin.id(), true);
        assertThat(changes(admin, HOME)).isTrue();
    }

    @Test
    void landNobodyClaimedStaysAsItWas() {
        assertThat(changes(stranger, FREE)).isTrue();
        assertThat(platform.land.rules.mayChange(Optional.empty(), Set.of(FREE)))
                .isTrue();
    }

    @Test
    void aLargeBlockAcrossTwoChunksNeedsBoth() {
        assertThat(changes(stranger, FREE, HOME)).isFalse();
        assertThat(changes(owner, FREE, HOME)).isTrue();
    }

    @Test
    void anExplosionNobodyCausedBreaksNoClaimAndTellsNobody() {
        assertThat(platform.land.rules.mayChange(Optional.empty(), Set.of(HOME)))
                .isFalse();
        assertThat(platform.messenger.sent).isEmpty();
    }

    @Test
    void withPlayerClaimsOffOnlyServerLandIsProtected() {
        claims.createServer("Spawn", FREE);
        ControlCoreApi.get().settings().write(SettingId.of("controlcore:player-claims"), Optional.empty(), "false");

        assertThat(changes(stranger, HOME)).isTrue();
        assertThat(platform.land.rules.mayChange(Optional.empty(), Set.of(HOME)))
                .isTrue();
        assertThat(changes(stranger, FREE)).isFalse();
    }

    @Test
    void aRefusedPlayerHearsWhoseLandItIsButNotWithEveryHit() {
        changes(stranger, HOME);
        changes(stranger, HOME);
        uses(stranger);

        assertThat(platform.messenger.textsTo(stranger.id()))
                .containsExactly("Home belongs to Owner. You can't do that here.");

        platform.clock.now = platform.clock.now.plusSeconds(3);
        changes(stranger, HOME);
        assertThat(platform.messenger.textsTo(stranger.id())).hasSize(2);
    }

    @Test
    void landOfTheServerIsNamedAsSuch() {
        claims.createServer("Spawn", FREE);

        changes(stranger, FREE);

        assertThat(platform.messenger.textsTo(stranger.id()))
                .containsExactly("Spawn belongs to Server. You can't do that here.");
    }

    @Test
    void theChunksWithinReach() {
        assertThat(ChunkSpot.within("default", 16, 16, 5)).containsExactly(HOME);
        assertThat(ChunkSpot.within("default", 28, 16, 5)).containsExactlyInAnyOrder(HOME, FREE);
        assertThat(ChunkSpot.within("default", 2.5, 2.5, 5))
                .containsExactlyInAnyOrder(
                        HOME,
                        new ChunkSpot("default", -1, 0),
                        new ChunkSpot("default", 0, -1),
                        new ChunkSpot("default", -1, -1));
    }

    private boolean changes(PlayerInfo player, ChunkSpot... spots) {
        return platform.land.rules.mayChange(Optional.of(player.id()), Set.of(spots));
    }

    private boolean uses(PlayerInfo player) {
        return platform.land.rules.mayUse(player.id(), HOME);
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(player.id(), List.of("settings", "admin"));
        return player;
    }
}
