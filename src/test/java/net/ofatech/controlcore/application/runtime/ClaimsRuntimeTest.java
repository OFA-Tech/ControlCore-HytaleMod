package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.ClaimFriends;
import net.ofatech.controlcore.api.ClaimsApi;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.Link;
import net.ofatech.controlcore.domain.event.ClaimChanged;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.ClaimInfo;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClaimsRuntimeTest extends RuntimeTestBase {

    private static final String WORLD = "default";
    private static final ChunkSpot HOME = new ChunkSpot(WORLD, 0, 0);

    private PlayerInfo admin;
    private PlayerInfo owner;
    private PlayerInfo friend;
    private PlayerInfo stranger;
    private ClaimsApi claims;
    private ModRuntime next;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        owner = normal("Owner");
        friend = normal("Friend");
        stranger = normal("Stranger");
        claims = ControlCoreApi.get().claims();
    }

    @AfterEach
    void stopTheSecond() {
        if (next != null) {
            next.shutdown();
        }
    }

    @Test
    void aClaimCoversExactlyItsChunk() {
        home();

        assertThat(claims.at(WORLD, 0, 0)).isPresent();
        assertThat(claims.at(WORLD, 31, 31)).isPresent();
        assertThat(claims.at(WORLD, 32, 0)).isEmpty();
        assertThat(claims.at(WORLD, -1, 0)).isEmpty();
        assertThat(claims.at("other", 0, 0)).isEmpty();
        assertThat(ChunkSpot.ofBlock(WORLD, -1, -33)).isEqualTo(new ChunkSpot(WORLD, -1, -2));
    }

    @Test
    void whoMayDoWhatInAPlayersClaim() {
        Claim home = home();

        rights(owner, true, true);
        rights(friend, false, false);
        rights(stranger, false, false);
        rights(admin, false, false);

        ok(claims.trust(home.id(), friend.id(), Trust.USE));
        rights(friend, false, true);
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        rights(friend, true, true);
        ok(claims.untrust(home.id(), friend.id()));
        rights(friend, false, false);

        ok(claims.setOpenToUse(home.id(), true));
        rights(stranger, false, true);
    }

    @Test
    void theQuestionForMachinesIgnoresAdminModeAndNothingElse() {
        Claim home = home();
        ok(claims.actingFor(admin.id()).setAdminMode(admin.id(), true));
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));

        assertThat(claims.mayBuild(admin.id(), WORLD, 5, 5)).isTrue();
        assertThat(claims.mayBuildWithoutAdminMode(admin.id(), WORLD, 5, 5)).isFalse();
        assertThat(claims.mayBuildWithoutAdminMode(owner.id(), WORLD, 5, 5)).isTrue();
        assertThat(claims.mayBuildWithoutAdminMode(friend.id(), WORLD, 5, 5)).isTrue();
        assertThat(claims.mayBuildWithoutAdminMode(stranger.id(), WORLD, 5, 5)).isFalse();
        assertThat(claims.mayBuildWithoutAdminMode(stranger.id(), WORLD, 32, 0)).isTrue();
        // Asking about somebody else is refused, as with mayBuild.
        assertThat(claims.actingFor(stranger.id()).mayBuildWithoutAdminMode(owner.id(), WORLD, 5, 5))
                .isFalse();
    }

    @Test
    void landNobodyClaimedIsFree() {
        rights(stranger, true, true);
    }

    @Test
    void anAdminWorksInOthersClaimsOnlyWithTheSwitchOnAndNotAfterJoiningAgain() {
        home();

        ok(claims.actingFor(admin.id()).setAdminMode(admin.id(), true));
        rights(admin, true, true);
        assertThat(code(claims.actingFor(stranger.id()).setAdminMode(stranger.id(), true)))
                .isEqualTo("Claims.Forbidden");
        rights(stranger, false, false);

        platform.connectedPublisher.publish(new net.ofatech.controlcore.domain.event.PlayerJoined(admin));
        rights(admin, false, false);
    }

    @Test
    void aServerClaimIsForTrustedPlayersAndAdminsWithTheSwitchOn() {
        Claim spawn = claims.actingFor(admin.id()).createServer("Spawn", HOME).value();

        assertThat(spawn.owner()).isEmpty();
        rights(admin, false, false);
        rights(stranger, false, false);
        ok(claims.trust(spawn.id(), friend.id(), Trust.BUILD));
        rights(friend, true, true);
        assertThat(code(claims.actingFor(stranger.id()).createServer("Mine", spot(5))))
                .isEqualTo("Claims.Forbidden");
    }

    @Test
    void aChunkBelongsToOneClaim() {
        home();

        assertThat(code(claims.create(stranger.id(), "Mine", HOME))).isEqualTo("Claims.Taken");
    }

    @Test
    void onlyTheOwnerOrAnAdminChangesAClaim() {
        Claim home = home();
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));

        ClaimsApi asFriend = claims.actingFor(friend.id());
        List<Result<?>> tried = List.of(
                asFriend.rename(home.id(), "Mine"),
                asFriend.addChunk(home.id(), spot(1)),
                asFriend.removeChunk(home.id(), HOME),
                asFriend.trust(home.id(), stranger.id(), Trust.USE),
                asFriend.untrust(home.id(), friend.id()),
                asFriend.setOpenToUse(home.id(), true),
                asFriend.transfer(home.id(), friend.id()),
                asFriend.delete(home.id()),
                asFriend.create(owner.id(), "For somebody else", spot(9)),
                asFriend.setLimit(friend.id(), 99),
                asFriend.resetLimit(friend.id()));

        assertThat(tried).extracting(ClaimsRuntimeTest::code).containsOnly("Claims.Forbidden");
        ok(claims.actingFor(owner.id()).rename(home.id(), "Base"));
        ok(claims.actingFor(admin.id()).rename(home.id(), "Castle"));
        assertThat(code(claims.actingFor(owner.id()).transfer(home.id(), friend.id())))
                .as("only admins move a claim to somebody else")
                .isEqualTo("Claims.Forbidden");
    }

    @Test
    void aStrangerCannotTellAnUnknownClaimFromAHiddenOne() {
        Claim home = home();
        ClaimsApi asStranger = claims.actingFor(stranger.id());

        assertThat(code(asStranger.rename(home.id(), "Mine"))).isEqualTo("Claims.Unknown");
        assertThat(code(asStranger.rename("nothing", "Mine"))).isEqualTo("Claims.Unknown");
    }

    @Test
    void aPlayerStopsAtTheLimitAndServerClaimsDoNot() {
        set("claim-chunks", "2");
        Claim home = home();
        ok(claims.addChunk(home.id(), spot(1)));

        assertThat(code(claims.actingFor(owner.id()).addChunk(home.id(), spot(2))))
                .isEqualTo("Claims.ChunkLimit");
        assertThat(code(claims.actingFor(owner.id()).create(owner.id(), "Second", spot(2))))
                .isEqualTo("Claims.ChunkLimit");

        ok(claims.setLimit(owner.id(), 3));
        assertThat(claims.limit(owner.id())).isEqualTo(3);
        ok(claims.actingFor(owner.id()).addChunk(home.id(), spot(2)));
        ok(claims.resetLimit(owner.id()));
        assertThat(claims.limit(owner.id())).isEqualTo(2);

        Claim spawn = claims.createServer("Spawn", spot(10)).value();
        for (int x = 11; x < 15; x++) {
            ok(claims.addChunk(spawn.id(), spot(x)));
        }
    }

    @Test
    void aLowerLimitTakesNothingAway() {
        Claim home = home();
        ok(claims.addChunk(home.id(), spot(1)));
        set("claim-chunks", "1");

        assertThat(claims.find(home.id()).orElseThrow().chunks()).hasSize(2);
        assertThat(code(claims.addChunk(home.id(), spot(2)))).isEqualTo("Claims.ChunkLimit");
        ok(claims.removeChunk(home.id(), spot(1)));
    }

    @Test
    void aPlayerHasALimitedNumberOfClaims() {
        set("claim-count", "1");
        home();

        assertThat(code(claims.create(owner.id(), "Second", spot(1)))).isEqualTo("Claims.ClaimLimit");
    }

    @Test
    void theLastChunkGoesOnlyWithTheClaim() {
        Claim home = home();

        assertThat(code(claims.removeChunk(home.id(), HOME))).isEqualTo("Claims.LastChunk");
        assertThat(code(claims.addChunk(home.id(), new ChunkSpot("other", 0, 0))))
                .isEqualTo("Claims.OtherWorld");
        ok(claims.delete(home.id()));
        rights(stranger, true, true);
    }

    @Test
    void playerClaimsTurnedOffProtectNothingAndComeBack() {
        Claim home = home();
        claims.createServer("Spawn", spot(1));
        set("player-claims", "false");

        rights(stranger, true, true);
        assertThat(claims.at(WORLD, 0, 0)).isEmpty();
        assertThat(claims.mayBuild(stranger.id(), WORLD, 32, 0)).isFalse();
        assertThat(code(claims.create(stranger.id(), "Mine", spot(2)))).isEqualTo("Claims.Off");
        assertThat(claims.find(home.id())).as("nothing is lost").isPresent();

        set("player-claims", "true");
        rights(stranger, false, false);
    }

    @Test
    void aStrangerLearnsOnlyNameOwnerAndWhetherItIsOpen() {
        Claim home = home();
        ok(claims.trust(home.id(), friend.id(), Trust.USE));

        for (PlayerInfo reader : List.of(owner, friend, admin)) {
            ClaimsApi reading = claims.actingFor(reader.id());
            assertThat(reading.all()).as(reader.name()).hasSize(1);
            assertThat(reading.of(owner.id())).as(reader.name()).hasSize(1);
            assertThat(reading.find(home.id())).as(reader.name()).isPresent();
            assertThat(reading.at(WORLD, 0, 0).orElseThrow().full()).isPresent();
        }
        ClaimsApi reading = claims.actingFor(stranger.id());
        assertThat(reading.all()).isEmpty();
        assertThat(reading.of(owner.id())).isEmpty();
        assertThat(reading.find(home.id())).isEmpty();
        ClaimInfo seen = reading.at(WORLD, 0, 0).orElseThrow();
        assertThat(seen.name()).isEqualTo("Home");
        assertThat(seen.owner()).contains(owner.id());
        assertThat(seen.openToUse()).isFalse();
        assertThat(seen.full()).isEmpty();
    }

    @Test
    void aPlayerAsksOnlyAboutThemselves() {
        home();
        ok(claims.setLimit(owner.id(), 3));
        ClaimsApi asStranger = claims.actingFor(stranger.id());

        assertThat(asStranger.mayBuild(owner.id(), WORLD, 0, 0)).isFalse();
        assertThat(asStranger.mayUse(owner.id(), WORLD, 0, 0)).isFalse();
        assertThat(asStranger.limit(owner.id())).isZero();
        assertThat(asStranger.limit(stranger.id())).isEqualTo(16);
    }

    @Test
    void aGroupModCanOnlyAddTrustInPlayerClaims() {
        home();
        claims.createServer("Spawn", spot(1));
        List<Boolean> failing = new ArrayList<>();
        ControlCoreApi.get()
                .links()
                .register(new Link(
                        "helixcore:family",
                        Text.of("Family"),
                        Text.of("Family"),
                        List.of(),
                        context -> context.offer(ClaimFriends.class, 0, (of, player) -> {
                            if (!failing.isEmpty()) {
                                throw new IllegalStateException("no");
                            }
                            return player.equals(friend.id()) ? Optional.of(Trust.BUILD) : Optional.empty();
                        })));
        platform.connectedPublisher.publish(new ServerStarted());

        rights(friend, true, true);
        rights(stranger, false, false);
        assertThat(claims.mayBuild(friend.id(), WORLD, 32, 0)).isFalse();

        assertThat(claims.mayBuildWithoutAdminMode(friend.id(), WORLD, 5, 5)).isTrue();
        assertThat(claims.mayBuildWithoutAdminMode(stranger.id(), WORLD, 5, 5)).isFalse();

        failing.add(true);
        rights(friend, false, false);
        rights(owner, true, true);
    }

    @Test
    void changesAreInHistoryUnderThePlayerAndAnnounced() {
        List<ClaimChanged> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(ClaimChanged.class, heard::add);
        Claim home =
                claims.actingFor(owner.id()).create(owner.id(), "Home", HOME).value();
        ok(claims.actingFor(owner.id()).rename(home.id(), "Base"));
        ok(claims.actingFor(owner.id()).rename(home.id(), "Base"));

        List<HistoryApi.Change> changes =
                ControlCoreApi.get().history().list(Optional.of(HistoryApi.Kind.CLAIM), "", 9);
        assertThat(changes).as("the same name again is no change").hasSize(2);
        assertThat(changes).allSatisfy(change -> assertThat(change.actor()).contains(owner.id()));
        assertThat(heard).hasSize(2).containsOnly(new ClaimChanged(home.id()));
    }

    @Test
    void onlyAdminsSeeClaimsInHistory() {
        Claim home = home();
        ok(claims.setLimit(owner.id(), 40));
        ok(claims.setAdminMode(admin.id(), true));
        HistoryApi history = ControlCoreApi.get().history();
        long created = history.list(Optional.of(HistoryApi.Kind.CLAIM), "", 0)
                .getLast()
                .id();

        for (PlayerInfo viewer : List.of(stranger, owner)) {
            HistoryApi theirs = history.actingFor(viewer.id());
            assertThat(theirs.list(Optional.empty(), "", 0))
                    .extracting(HistoryApi.Change::kind)
                    .doesNotContain(HistoryApi.Kind.CLAIM);
            assertThat(theirs.list(Optional.of(HistoryApi.Kind.CLAIM), "", 0)).isEmpty();
            assertThat(theirs.list(Optional.empty(), home.id(), 0)).isEmpty();
            assertThat(code(theirs.rollback(created))).isEqualTo("History.Unknown");
        }
        assertThat(history.actingFor(admin.id()).list(Optional.of(HistoryApi.Kind.CLAIM), "", 0))
                .hasSize(3);
    }

    @Test
    void everythingIsThereAfterARestart() throws IOException {
        Claim home = home();
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        ok(claims.setLimit(owner.id(), 40));
        Claim before = claims.find(home.id()).orElseThrow();

        restart();

        assertThat(claims.find(home.id())).contains(before);
        assertThat(claims.limit(owner.id())).isEqualTo(40);
        assertThat(claims.problem()).isEmpty();
    }

    @Test
    void theLastReadableCopyGoesOnProtectingUntilAnAdminAcceptsIt() throws IOException {
        Claim home = home();
        Files.writeString(platform.claimFile, "{\"broken\":");

        for (int restarts = 0; restarts < 2; restarts++) {
            restart();
            assertThat(claims.problem()).contains(ClaimsApi.Problem.USING_COPY);
            rights(owner, true, true);
            rights(stranger, false, false);
            assertThat(code(claims.rename(home.id(), "Base"))).isEqualTo("Claims.Unreadable");
            assertThat(code(claims.create(stranger.id(), "Mine", spot(1)))).isEqualTo("Claims.Unreadable");
        }

        assertThat(code(claims.actingFor(owner.id()).acceptWhatIsLeft())).isEqualTo("Claims.Forbidden");
        ok(claims.actingFor(admin.id()).acceptWhatIsLeft());
        assertThat(claims.problem()).isEmpty();
        rights(stranger, false, false);
        ok(claims.rename(home.id(), "Base"));
        restart();
        assertThat(claims.find(home.id()).orElseThrow().name()).isEqualTo("Base");
    }

    @Test
    void nobodyArrivesAnywhereByRequestWhileNobodyKnowsWhoseLandIsWhose() {
        home();
        platform.lockedFiles.add(platform.claimFile.getFileName().toString());
        platform.lockedFiles.add(copy().getFileName().toString());
        FakePlatform server = restart();
        var requests = ControlCoreApi.get().teleportRequests();

        ok(requests.ask(stranger.id(), friend.id(), false));
        ok(requests.accept(friend.id(), stranger.id()));
        for (int i = 0; i < 5; i++) {
            server.clock.now = server.clock.now.plusSeconds(1);
            server.scheduler.runAll();
        }

        assertThat(server.admin.moved).isEmpty();
    }

    @Test
    void filesThatAreOnlyLockedAreTriedAgain() {
        Claim home = home();
        platform.lockedFiles.add(platform.claimFile.getFileName().toString());
        platform.lockedFiles.add(copy().getFileName().toString());
        FakePlatform server = restart();
        List<ClaimChanged> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(ClaimChanged.class, heard::add);

        assertThat(claims.problem()).contains(ClaimsApi.Problem.NOTHING_READABLE);
        assertThat(code(claims.acceptWhatIsLeft())).isEqualTo("Claims.Unreadable");
        server.lockedFiles.clear();
        server.clock.now = server.clock.now.plusSeconds(11);

        assertThat(claims.problem()).isEmpty();
        rights(stranger, false, false);
        assertThat(heard).containsExactly(new ClaimChanged(home.id()));
        ok(claims.rename(home.id(), "Base"));
    }

    @Test
    void acceptingTheCopyChangesNoClaimSoItSendsNoEvent() throws IOException {
        Claim home = home();
        Files.writeString(platform.claimFile, "{\"broken\":");
        restart();
        List<ClaimChanged> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(ClaimChanged.class, heard::add);
        List<Claim> before = claims.all();
        assertThat(before).extracting(Claim::id).containsExactly(home.id());

        ok(claims.acceptWhatIsLeft());

        assertThat(claims.all()).isEqualTo(before);
        assertThat(heard).isEmpty();
    }

    @Test
    void acceptingNeverReplacesACopyThatIsOnlyLocked() throws IOException {
        home();
        String kept = Files.readString(copy());
        Files.writeString(platform.claimFile, "{\"broken\":");
        platform.lockedFiles.add(copy().getFileName().toString());
        FakePlatform server = restart();

        assertThat(code(claims.acceptWhatIsLeft())).isEqualTo("Claims.Unreadable");
        assertThat(copy()).hasContent(kept);
        server.lockedFiles.clear();
        server.clock.now = server.clock.now.plusSeconds(11);

        assertThat(claims.problem()).contains(ClaimsApi.Problem.USING_COPY);
        rights(stranger, false, false);
    }

    @Test
    void aHandEditWithAMistakeKeepsTheFileAndUsesTheCopy() throws IOException {
        home();
        String edited = Files.readString(platform.claimFile).replace(owner.id().toString(), "nobody");
        Files.writeString(platform.claimFile, edited);

        restart();

        assertThat(claims.problem()).contains(ClaimsApi.Problem.USING_COPY);
        rights(stranger, false, false);
        assertThat(Files.readString(platform.claimFile)).isEqualTo(edited);
    }

    @Test
    void withoutAReadableCopyNobodyClaimsUntilAnAdminAcceptsTheEmptyList() throws IOException {
        home();
        Files.writeString(platform.claimFile, "{\"broken\":");
        Files.writeString(copy(), "{\"broken\":");

        for (int restarts = 0; restarts < 2; restarts++) {
            restart();
            assertThat(claims.problem()).contains(ClaimsApi.Problem.NOTHING_READABLE);
            rights(stranger, true, true);
            assertThat(claims.mayBuildWithoutAdminMode(stranger.id(), WORLD, 5, 5))
                    .isTrue();
            assertThat(code(claims.create(stranger.id(), "Mine", HOME))).isEqualTo("Claims.Unreadable");
        }

        ok(claims.acceptWhatIsLeft());
        ok(claims.create(stranger.id(), "Mine", HOME));
    }

    @Test
    void twoClaimsWithTheSameChunkInTheFileTheOlderKeepsIt() throws IOException {
        Claim older = home();
        platform.clock.now = platform.clock.now.plusSeconds(60);
        Claim newer = claims.create(stranger.id(), "Later", spot(1)).value();
        ok(claims.addChunk(newer.id(), spot(2)));
        String text = Files.readString(platform.claimFile);
        String same = text.replaceAll("\"x\":\\s*1\\b", "\"x\": 0");
        assertThat(same).isNotEqualTo(text);
        Files.writeString(platform.claimFile, same);

        restart();

        assertThat(claims.problem()).isEmpty();
        assertThat(claims.at(WORLD, 0, 0).orElseThrow().full().orElseThrow().id())
                .isEqualTo(older.id());
        assertThat(claims.at(WORLD, 64, 0).orElseThrow().full().orElseThrow().id())
                .isEqualTo(newer.id());
    }

    @Test
    void aDamagedFileWithoutAnyCopyNeverLooksLikeANewServer() throws IOException {
        home();
        Files.writeString(platform.claimFile, "{\"broken\":");
        Files.delete(copy());

        for (int restarts = 0; restarts < 2; restarts++) {
            restart();
            assertThat(claims.problem()).contains(ClaimsApi.Problem.NOTHING_READABLE);
        }
    }

    @Test
    void aFileOfANewerVersionIsNeverWrittenOver() throws IOException {
        home();
        String newer = Files.readString(platform.claimFile).replaceFirst("(\"saveVersion\":\\s*)1", "$19");
        assertThat(newer).contains("9");
        Files.writeString(platform.claimFile, newer);

        restart();

        assertThat(claims.problem()).contains(ClaimsApi.Problem.USING_COPY);
        rights(stranger, false, false);
        assertThat(code(claims.acceptWhatIsLeft())).isEqualTo("Saves.Protected");
        assertThat(claims.problem()).contains(ClaimsApi.Problem.USING_COPY);
        assertThat(Files.readString(platform.claimFile)).isEqualTo(newer);
    }

    @Test
    void everyAdminChangeThatTakesSomethingFromAPlayerKeepsTheFileFromBefore() {
        ClaimsApi asAdmin = claims.actingFor(admin.id());
        String id = home().id();
        ok(claims.addChunk(id, spot(1)));
        ok(claims.trust(id, friend.id(), Trust.BUILD));

        kept("removeChunk", () -> ok(asAdmin.removeChunk(id, spot(1))));
        kept("lower trust", () -> ok(asAdmin.trust(id, friend.id(), Trust.USE)));
        kept("untrust", () -> ok(asAdmin.untrust(id, friend.id())));
        kept("rename", () -> ok(asAdmin.rename(id, "Theirs")));
        kept("open", () -> ok(asAdmin.setOpenToUse(id, true)));
        kept("close", () -> ok(asAdmin.setOpenToUse(id, false)));
        kept("lower limit", () -> ok(asAdmin.setLimit(owner.id(), 2)));
        kept("transfer", () -> ok(asAdmin.transfer(id, stranger.id())));
        kept("delete", () -> ok(asAdmin.delete(id)));
    }

    @Test
    void anAdminRollingBackAnothersChangeKeepsTheFileFromBefore() {
        String id = home().id();
        ok(claims.addChunk(id, spot(1)));

        kept(
                "rollback",
                () -> ok(ControlCoreApi.get().history().actingFor(admin.id()).rollback(latest().id())));
        assertThat(claims.find(id).orElseThrow().chunks()).containsExactly(HOME);
    }

    @Test
    void aChangeThatTakesNothingKeepsNoCopy() {
        ClaimsApi asAdmin = claims.actingFor(admin.id());
        String id = home().id();
        ClaimsApi asOwner = claims.actingFor(owner.id());
        ok(asOwner.addChunk(id, spot(1)));
        ok(asOwner.removeChunk(id, spot(1)));
        ok(asOwner.rename(id, "Mine"));
        ok(asAdmin.addChunk(id, spot(2)));
        ok(asAdmin.trust(id, friend.id(), Trust.USE));
        ok(asAdmin.trust(id, friend.id(), Trust.BUILD));
        ok(asAdmin.rename(id, "Mine"));
        ok(asAdmin.setLimit(owner.id(), 40));
        ok(asAdmin.resetLimit(stranger.id()));
        ClaimsApi ownClaim = claims.actingFor(admin.id());
        String own = ownClaim.create(admin.id(), "Own", spot(9)).value().id();
        ok(ownClaim.delete(own));

        assertThat(copiesBeforeAdmin()).isEmpty();
    }

    @Test
    void theNewestTenCopiesAreKeptAndAnOldOneStays() throws IOException {
        Path old = platform.claimFile.resolveSibling(platform.claimFile.getFileName() + ".before-admin");
        Files.writeString(old, "from before");
        String id = home().id();
        for (int x = 1; x <= 12; x++) {
            ok(claims.addChunk(id, spot(x)));
        }
        List<String> before = new ArrayList<>();
        for (int x = 1; x <= 12; x++) {
            before.add(Files.readString(platform.claimFile));
            ok(claims.actingFor(admin.id()).removeChunk(id, spot(x)));
        }

        assertThat(copiesBeforeAdmin()).extracting(this::text).containsExactlyElementsOf(before.subList(2, 12));
        assertThat(old).hasContent("from before");
    }

    @Test
    void landInAWorldOfAModThatIsNotInstalledIsNeverRemovedAndWorksWhenTheWorldIsBack() throws IOException {
        String dungeon = "acme-dungeon";
        Claim home = home();
        Claim camp =
                claims.create(owner.id(), "Camp", new ChunkSpot(dungeon, 3, 4)).value();
        Claim hall = claims.actingFor(admin.id())
                .createServer("Hall", new ChunkSpot(dungeon, 5, 5))
                .value();
        String saved = Files.readString(platform.claimFile);

        FakePlatform away = restart();
        away.blocks.gone.add(dungeon);
        away.clock.now = away.clock.now.plus(java.time.Duration.ofDays(400));
        away.scheduler.runAll();
        assertThat(claims.all()).extracting(Claim::id).contains(home.id(), camp.id(), hall.id());
        assertThat(Files.readString(platform.claimFile)).isEqualTo(saved);

        restart();

        assertThat(claims.all()).extracting(Claim::id).contains(home.id(), camp.id(), hall.id());
        assertThat(claims.at(dungeon, 3 * 32 + 1, 4 * 32 + 1)).isPresent();
        assertThat(Files.readString(platform.claimFile)).isEqualTo(saved);
    }

    @Test
    void aCopyPutBackGivesTheClaimsBack() throws IOException {
        Claim home = home();
        ok(claims.actingFor(admin.id()).delete(home.id()));

        next = null;
        runtime.shutdown();
        Files.copy(copiesBeforeAdmin().getFirst(), platform.claimFile, StandardCopyOption.REPLACE_EXISTING);
        restart();

        assertThat(claims.find(home.id())).contains(home);
    }

    @Test
    void aCopyThatCannotBeMadeHoldsNothingUp() {
        String id = home().id();
        platform.lockedFiles.add(platform.claimFile.getFileName() + ".before-admin");

        ok(claims.actingFor(admin.id()).rename(id, "Theirs"));
        ok(claims.actingFor(admin.id()).delete(id));

        assertThat(copiesBeforeAdmin()).isEmpty();
    }

    @Test
    void aNewCopyIsTheNewestEvenWhenTheClockWentBack() throws IOException {
        String id = home().id();
        Files.writeString(
                platform.claimFile.resolveSibling(platform.claimFile.getFileName() + ".before-admin-9000000000000"),
                "from a clock ahead");

        kept("rename", () -> ok(claims.actingFor(admin.id()).rename(id, "Theirs")));
    }

    @Test
    void aDamagedNewestCopyDoesNotStopTheNextOne() throws IOException {
        String id = home().id();
        Path damaged =
                platform.claimFile.resolveSibling(platform.claimFile.getFileName() + ".before-admin-9000000000000");
        Files.write(damaged, new byte[] {(byte) 0xff, (byte) 0xfe, 0});

        String before = text(platform.claimFile);
        ok(claims.actingFor(admin.id()).rename(id, "Theirs"));

        assertThat(copiesBeforeAdmin()).hasSize(2);
        assertThat(text(copiesBeforeAdmin().getLast())).isEqualTo(before);
    }

    private void kept(String change, Runnable act) {
        String before = text(platform.claimFile);
        int had = copiesBeforeAdmin().size();
        act.run();
        assertThat(copiesBeforeAdmin()).as(change).hasSize(had + 1);
        assertThat(text(copiesBeforeAdmin().getLast())).as(change).isEqualTo(before);
    }

    private List<Path> copiesBeforeAdmin() {
        try (Stream<Path> files = Files.list(platform.claimFile.getParent())) {
            return files.filter(path -> path.getFileName()
                            .toString()
                            .startsWith(platform.claimFile.getFileName() + ".before-admin-"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String text(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void historyUndoesEveryKindOfChange() {
        Claim home = home();
        ok(claims.trust(home.id(), friend.id(), Trust.BUILD));
        rollbackLatest();
        rights(friend, false, false);

        ok(claims.setLimit(owner.id(), 40));
        rollbackLatest();
        assertThat(claims.limit(owner.id())).isEqualTo(16);

        ok(claims.setAdminMode(admin.id(), true));
        rollbackLatest();
        rights(admin, false, false);

        ok(claims.delete(home.id()));
        rollbackLatest();
        assertThat(claims.find(home.id())).contains(home);
    }

    @Test
    void aDeletedClaimDoesNotComeBackOnLandSomebodyElseHasNow() {
        Claim home = home();
        ok(claims.delete(home.id()));
        long deleted = latest().id();
        ok(claims.create(stranger.id(), "Mine", HOME));

        assertThat(code(ControlCoreApi.get().history().rollback(deleted))).isEqualTo("Claims.Taken");
        rights(stranger, true, true);
        rights(owner, false, false);
    }

    @Test
    void aListenerMayWaitForAnotherThreadThatChangesClaims() {
        List<Result<Claim>> other = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(ClaimChanged.class, event -> {
            if (other.isEmpty()) {
                other.add(null);
                other.set(
                        0,
                        java.util.concurrent.CompletableFuture.supplyAsync(
                                        () -> claims.create(stranger.id(), "Next door", spot(1)))
                                .orTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                                .join());
            }
        });

        home();

        assertThat(other).singleElement().satisfies(ClaimsRuntimeTest::ok);
    }

    private static HistoryApi.Change latest() {
        return ControlCoreApi.get()
                .history()
                .list(Optional.of(HistoryApi.Kind.CLAIM), "", 1)
                .getFirst();
    }

    private static void rollbackLatest() {
        ok(ControlCoreApi.get().history().rollback(latest().id()));
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(player.id(), List.of("settings", "admin"));
        return player;
    }

    private Claim home() {
        return claims.create(owner.id(), "Home", HOME).value();
    }

    private static ChunkSpot spot(int x) {
        return new ChunkSpot(WORLD, x, 0);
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

    private static String code(Result<?> result) {
        return result.isFailure() ? result.error().code() : "ok";
    }

    private Path copy() {
        return platform.claimFile.resolveSibling(platform.claimFile.getFileName() + ".last-good");
    }

    private FakePlatform restart() {
        (next == null ? runtime : next).shutdown();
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
        return again;
    }
}
