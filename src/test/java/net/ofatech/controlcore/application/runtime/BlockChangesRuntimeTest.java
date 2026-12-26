package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.BlockBreak;
import net.ofatech.controlcore.api.BlockChangesApi;
import net.ofatech.controlcore.api.ClaimsApi;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.event.BlockChanged;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.block.BlockActor;
import net.ofatech.controlcore.domain.model.block.BlockChange;
import net.ofatech.controlcore.domain.model.block.BlockDrop;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import net.ofatech.controlcore.fakes.FakeWorldBlocks;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BlockChangesRuntimeTest extends RuntimeTestBase {

    private static final BlockSpot IN = new BlockSpot("default", 5, 60, 5);
    private static final BlockSpot EDGE = new BlockSpot("default", -1, 60, 5);
    private static final BlockSpot OUT = new BlockSpot("default", 100, 60, 5);
    private static final String STONE = "Test_Stone";

    private PlayerInfo owner;
    private PlayerInfo stranger;
    private ClaimsApi claims;
    private Claim home;
    private BlockChangesApi blocks;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        owner = platform.players.join("Owner");
        stranger = platform.players.join("Stranger");
        claims = ControlCoreApi.get().claims();
        home = claims.create(owner.id(), "Home", ChunkSpot.ofBlock("default", 5, 5))
                .value();
        blocks = ControlCoreApi.get().blockChanges();
        platform.blocks.put(IN, STONE);
        platform.blocks.put(OUT, STONE);
    }

    @Test
    void aBreakShowsTheDropsAndHandsOverTheSameOnes() {
        BlockBreak prepared = blocks.prepareBreak(machine(owner), IN).value();

        assertThat(platform.blocks.blocks).containsKey(IN);
        List<BlockDrop> shown = prepared.preview();
        assertThat(prepared.finish().value()).isEqualTo(shown);
        assertThat(platform.blocks.blocks).doesNotContainKey(IN);
        assertThat(platform.blocks.rolls).isEqualTo(1);
    }

    @Test
    void aRefusedFinishGivesNothing() {
        BlockBreak twice = blocks.prepareBreak(machine(owner), IN).value();
        assertThat(twice.finish().isSuccess()).isTrue();
        platform.blocks.put(IN, STONE);
        assertThat(code(twice.finish())).isEqualTo("Blocks.Changed");
        assertThat(platform.blocks.blocks).containsKey(IN);

        BlockBreak late = blocks.prepareBreak(machine(owner), IN).value();
        platform.blocks.tick++;
        assertThat(code(late.finish())).isEqualTo("Blocks.Changed");

        BlockBreak other = blocks.prepareBreak(machine(owner), IN).value();
        platform.blocks.put(IN, "Test_Gold");
        assertThat(code(other.finish())).isEqualTo("Blocks.Changed");

        BlockBreak failing = blocks.prepareBreak(machine(owner), IN).value();
        platform.blocks.works = false;
        assertThat(code(failing.finish())).isEqualTo("Blocks.Changed");
    }

    @Test
    void placingPutsTheBlockThere() {
        BlockSpot free = new BlockSpot("default", 6, 60, 5);

        assertThat(blocks.place(machine(owner), free, STONE, 0).isSuccess()).isTrue();
        assertThat(platform.blocks.blocks).containsKey(free);
        assertThat(code(blocks.place(machine(owner), free, STONE, 0))).isEqualTo("Blocks.NoRoom");
        assertThat(code(blocks.place(machine(owner), OUT, "Nonsense", 0))).isEqualTo("Blocks.UnknownBlock");
    }

    @Test
    void theCallItselfHasToBePossible() {
        platform.blocks.onThread = false;
        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.WrongThread");
        platform.blocks.onThread = true;
        platform.blocks.loaded = false;
        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.NotLoaded");
        platform.blocks.loaded = true;
        assertThat(refusal(machine(owner), EDGE)).isEqualTo("Blocks.Nothing");
        assertThat(refusal(BlockActor.machine("mymod", Optional.empty(), IN), OUT))
                .isEqualTo("Blocks.NoOwner");
    }

    @Test
    void aMachineWithNoKnownOwnerHasNoRightsOnLandNobodyOwnsEither() {
        BlockActor orphan = BlockActor.machine("mymod", Optional.empty(), IN);
        BlockSpot free = new BlockSpot("default", 6, 60, 5);
        set("machines-of-absent-players", "everywhere");

        for (BlockSpot where : List.of(IN, OUT)) {
            assertThat(refusal(orphan, where)).isEqualTo("Blocks.NoOwner");
            assertThat(code(blocks.ask(orphan, where, BlockChange.Kind.BREAK))).isEqualTo("Blocks.NoOwner");
        }
        assertThat(code(blocks.place(orphan, free, STONE, 0))).isEqualTo("Blocks.NoOwner");
        assertThat(platform.blocks.blocks).containsKeys(IN, OUT).doesNotContainKey(free);
    }

    @Test
    void claimsCountForEveryCellOfALargeBlock() {
        assertThat(refusal(machine(stranger), IN)).isEqualTo("Blocks.Claimed");
        assertThat(refusal(machine(stranger), OUT)).isEmpty();
        assertThat(code(blocks.place(machine(stranger), EDGE, FakeWorldBlocks.WIDE, 0)))
                .isEqualTo("Blocks.Claimed");
        assertThat(blocks.place(machine(stranger), EDGE, STONE, 0).isSuccess()).isTrue();

        claims.trust(home.id(), stranger.id(), Trust.BUILD);
        assertThat(refusal(machine(stranger), IN)).isEmpty();
    }

    @Test
    void adminModeNeverWidensWhatAMachineReaches() {
        BlockSpot free = new BlockSpot("default", 6, 60, 5);
        assertThat(claims.setAdminMode(stranger.id(), true).isSuccess()).isTrue();
        assertThat(claims.setAdminMode(owner.id(), true).isSuccess()).isTrue();

        assertThat(refusal(machine(stranger), IN)).isEqualTo("Blocks.Claimed");
        assertThat(code(blocks.place(machine(stranger), free, STONE, 0))).isEqualTo("Blocks.Claimed");
        assertThat(refusal(machine(owner), IN)).isEmpty();
        assertThat(blocks.place(machine(owner), free, STONE, 0).isSuccess()).isTrue();
        // By hand admin mode still counts.
        BlockActor byHand = BlockActor.player("mymod", stranger.id());
        assertThat(refusal(byHand, IN)).isEmpty();
        assertThat(blocks.place(byHand, new BlockSpot("default", 7, 60, 5), STONE, 0)
                        .isSuccess())
                .isTrue();

        claims.trust(home.id(), stranger.id(), Trust.BUILD);
        assertThat(refusal(machine(stranger), IN)).isEmpty();
    }

    @Test
    void aMachineWhoseOwnerIsAwayWorksOnlyOnTheOwnersLand() {
        claims.trust(home.id(), stranger.id(), Trust.BUILD);
        platform.players.leave(owner);
        platform.players.leave(stranger);

        assertThat(refusal(machine(owner), IN)).isEmpty();
        assertThat(refusal(machine(owner), OUT)).isEqualTo("Blocks.OwnerAway");
        assertThat(refusal(machine(stranger), IN)).isEqualTo("Blocks.OwnerAway");

        set("machines-of-absent-players", "everywhere");
        assertThat(refusal(machine(owner), OUT)).isEmpty();
        assertThat(refusal(machine(stranger), IN)).isEmpty();
        claims.untrust(home.id(), stranger.id());
        assertThat(refusal(machine(stranger), IN)).isEqualTo("Blocks.Claimed");

        set("machines-of-absent-players", "nowhere");
        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.OwnerAway");
    }

    @Test
    void anOwnerInAnotherWorldCountsAsAway() {
        platform.blocks.elsewhere.add(owner.id());

        assertThat(refusal(machine(owner), IN)).isEmpty();
        assertThat(refusal(machine(owner), OUT)).isEqualTo("Blocks.OwnerAway");
        assertThat(platform.blocks.askedAs).containsOnly(Optional.empty());
    }

    @Test
    void machinesOfAbsentPlayersStandStillWhilePlayerClaimsAreOffAndOnServerLand() {
        claims.createServer("Spawn", ChunkSpot.ofBlock("default", OUT.x(), OUT.z()));
        assertThat(refusal(machine(owner), OUT)).isEqualTo("Blocks.Claimed");

        platform.players.leave(owner);
        set("player-claims", "false");
        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.OwnerAway");
    }

    @Test
    void natureLeavesClaimsAloneUnlessAnAdminAllowsIt() {
        BlockActor storm = BlockActor.nature("weather");
        assertThat(refusal(storm, OUT)).isEmpty();
        assertThat(refusal(storm, IN)).isEqualTo("Blocks.Claimed");

        set("nature-in-claims", "true");
        assertThat(refusal(storm, IN)).isEmpty();

        set("nature-changes-blocks", "false");
        assertThat(refusal(storm, OUT)).isEqualTo("Blocks.TurnedOff");
        assertThat(refusal(machine(owner), IN)).isEmpty();
        set("machines-change-blocks", "false");
        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.TurnedOff");
        assertThat(refusal(BlockActor.player("mymod", owner.id()), IN)).isEmpty();
    }

    @Test
    void blocksWithContentAreLeftToPlayers() {
        platform.blocks.putChest(IN);

        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.HasContent");
        assertThat(refusal(BlockActor.player("mymod", owner.id()), IN)).isEmpty();
    }

    @Test
    void nobodyUsesUpTheShareOfTheOthers() {
        set("block-changes-per-tick", "5");
        set("block-changes-per-owner", "2");
        BlockActor storm = BlockActor.nature("weather");

        assertThat(refusal(machine(owner), IN)).isEmpty();
        assertThat(refusal(machine(owner), IN)).isEmpty();
        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.Busy");
        assertThat(refusal(storm, OUT)).isEmpty();
        assertThat(refusal(storm, OUT)).isEmpty();
        assertThat(refusal(storm, OUT)).isEqualTo("Blocks.Busy");
        assertThat(refusal(machine(stranger), OUT)).isEmpty();
        assertThat(refusal(machine(stranger), OUT)).isEqualTo("Blocks.Busy");

        platform.blocks.tick++;
        assertThat(refusal(machine(owner), IN)).isEmpty();
    }

    @Test
    void aGuardCanRefuseButNotAllow() {
        List<BlockChange> asked = new ArrayList<>();
        var guard = blocks.guard("otherclaims", change -> {
            asked.add(change);
            return !change.at().equals(OUT);
        });

        assertThat(refusal(machine(owner), IN)).isEmpty();
        assertThat(refusal(machine(owner), OUT)).isEqualTo("Blocks.Refused");
        assertThat(refusal(machine(stranger), IN)).isEqualTo("Blocks.Claimed");
        assertThat(asked).hasSize(2);
        assertThat(asked.getFirst().blockId()).isEqualTo(STONE);
        assertThat(asked.getFirst().cells()).containsExactly(IN);

        guard.close();
        assertThat(refusal(machine(owner), OUT)).isEmpty();
    }

    @Test
    @SuppressWarnings("try") // a guard only has to be there while its block runs
    void aGuardThatFailsRefusesAndIsLoggedOnce() {
        try (var broken = blocks.guard("broken", change -> {
            throw new NoSuchMethodError("old version");
        })) {
            assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.Refused");
            assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.Refused");
        }
        assertThat(platform.log.lines.stream().filter(line -> line.contains("guard of broken")))
                .hasSize(1);

        try (var silent = blocks.guard("silent", change -> null)) {
            assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.Refused");
        }
    }

    @Test
    void aGuardIsCalledWithoutOurLocksAndCannotAskBack() {
        List<String> answers = new ArrayList<>();
        blocks.guard("curious", change -> {
            platform.noteLocks("guard");
            answers.add(refusal(machine(owner), OUT));
            return true;
        });

        assertThat(refusal(machine(owner), IN)).isEmpty();
        assertThat(answers).containsExactly("Blocks.Nested");
    }

    @Test
    void aBlockThatChangesWhileOthersAreAskedIsLeftAlone() {
        blocks.guard("builder", change -> {
            platform.blocks.put(IN, "Test_Gold");
            return true;
        });

        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.Changed");
        assertThat(platform.blocks.blocks.get(IN).id()).isEqualTo("Test_Gold");
    }

    @Test
    void landClaimedWhileOthersAreAskedCounts() {
        blocks.guard(
                "claimer",
                change -> claims.create(owner.id(), "New", ChunkSpot.ofBlock("default", 100, 5))
                        .isSuccess());

        assertThat(refusal(machine(stranger), OUT)).isEqualTo("Blocks.Claimed");
    }

    @Test
    void otherProtectionModsAreAskedAsTheOwnerWhoIsHere() {
        platform.blocks.listener = (change, as) -> false;
        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.Refused");
        assertThat(platform.blocks.askedAs).containsExactly(Optional.of(owner.id()));

        platform.players.leave(owner);
        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.Refused");
        assertThat(platform.blocks.askedAs).last().isEqualTo(Optional.empty());
    }

    @Test
    void ourOwnGateLetsTheAskedChangePassAndNothingElse() {
        platform.players.leave(owner);
        List<Boolean> gate = new ArrayList<>();
        platform.blocks.listener = (change, as) -> {
            gate.add(platform.land.rules.mayChange(as, Set.of(IN.chunk())));
            gate.add(platform.land.rules.mayChange(as, Set.of(IN.chunk(), EDGE.chunk())));
            return gate.getFirst();
        };

        assertThat(refusal(machine(owner), IN)).isEmpty();
        assertThat(gate).containsExactly(true, false);
        assertThat(platform.land.rules.mayChange(Optional.empty(), Set.of(IN.chunk())))
                .isFalse();
    }

    @Test
    void aListenerCanTellAMachineFromTheHandOfThePlayer() {
        List<Optional<BlockChange>> seen = new ArrayList<>();
        platform.blocks.listener = (change, as) -> {
            seen.add(blocks.current());
            throw new IllegalStateException("listener failed");
        };

        assertThat(blocks.current()).isEmpty();
        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.Refused");
        assertThat(seen.getFirst().orElseThrow().actor()).isEqualTo(machine(owner));
        assertThat(blocks.current()).isEmpty();
    }

    @Test
    void everybodyHearsOfAChangeButNotOfAQuestion() {
        List<BlockChanged> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(BlockChanged.class, heard::add);

        assertThat(blocks.ask(machine(owner), IN, BlockChange.Kind.BREAK).isSuccess())
                .isTrue();
        BlockBreak prepared = blocks.prepareBreak(machine(owner), IN).value();
        assertThat(heard).isEmpty();

        prepared.finish();
        assertThat(heard).hasSize(1);
        assertThat(heard.getFirst().change().actor()).isEqualTo(machine(owner));
        assertThat(heard.getFirst().change().kind()).isEqualTo(BlockChange.Kind.BREAK);
    }

    @Test
    void withoutReadableClaimsNothingIsChangedUntilAnAdminDecides() throws Exception {
        runtime.shutdown();
        Files.writeString(platform.claimFile, "{ broken");
        Files.writeString(platform.claimFile.resolveSibling(platform.claimFile.getFileName() + ".last-good"), "broken");
        FakePlatform next = new FakePlatform();
        next.claimFile = platform.claimFile;
        next.blocks.put(OUT, STONE);
        next.players.join("Owner");
        var again = new ModRuntime(next, RuntimeTestBase.class.getClassLoader());
        try {
            again.setup();
            again.start();
            blocks = ControlCoreApi.get().blockChanges();

            assertThat(refusal(machine(owner), OUT)).isEqualTo("Blocks.ClaimsUnreadable");
            assertThat(refusal(BlockActor.nature("weather"), OUT)).isEqualTo("Blocks.ClaimsUnreadable");
            assertThat(refusal(BlockActor.player("mymod", owner.id()), OUT)).isEqualTo("Blocks.ClaimsUnreadable");
            assertThat(next.land.rules.mayChange(Optional.of(owner.id()), Set.of(OUT.chunk())))
                    .isTrue();
        } finally {
            again.shutdown();
        }
    }

    @Test
    void aWorldThatIsGoneIsForgotten() {
        set("block-changes-per-owner", "1");
        BlockSpot dungeon = new BlockSpot("dungeon", OUT.x(), OUT.y(), OUT.z());
        platform.blocks.put(dungeon, "Test_Stone");
        assertThat(refusal(machine(owner), dungeon)).isEmpty();
        assertThat(refusal(machine(owner), dungeon)).isEqualTo("Blocks.Busy");

        platform.blocks.gone.add("dungeon");
        assertThat(refusal(machine(owner), OUT)).isEmpty();
        platform.blocks.gone.clear();

        assertThat(refusal(machine(owner), dungeon)).isEmpty();
    }

    private static BlockActor machine(PlayerInfo player) {
        return BlockActor.machine("mymod", Optional.of(player.id()), new BlockSpot("default", 1, 60, 1));
    }

    /** The code of the refusal, or nothing if the block may be broken. */
    private String refusal(BlockActor actor, BlockSpot at) {
        Result<BlockBreak> asked = blocks.prepareBreak(actor, at);
        return asked.isSuccess() ? "" : code(asked);
    }

    private static String code(Result<?> result) {
        assertThat(result.isFailure()).isTrue();
        return result.error().code();
    }

    private static void set(String key, String value) {
        assertThat(ControlCoreApi.get()
                        .settings()
                        .write(SettingId.of("controlcore:" + key), Optional.empty(), value)
                        .isSuccess())
                .isTrue();
    }

    @Test
    void anotherModThatRecursesForeverCountsAsNo() {
        platform.blocks.listener = (change, as) -> {
            throw new StackOverflowError();
        };

        assertThat(refusal(machine(owner), IN)).isEqualTo("Blocks.Refused");
    }
}
