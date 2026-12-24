package net.ofatech.controlcore.infrastructure.platforms.hytale.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.builtin.adventure.farming.interactions.ChangeFarmingStageInteraction;
import com.hypixel.hytale.builtin.adventure.farming.interactions.FertilizeSoilInteraction;
import com.hypixel.hytale.builtin.adventure.farming.interactions.HarvestCropInteraction;
import com.hypixel.hytale.builtin.adventure.farming.interactions.UseWateringCanInteraction;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.DependencyGraph;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.component.system.ISystem;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.asset.type.blockhitbox.BlockBoundingBoxes.RotatedVariantBoxes;
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.client.ChangeBlockInteraction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.client.ChangeStateInteraction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.client.CycleBlockGroupInteraction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.client.PlaceFluidInteraction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.client.UseBlockInteraction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.server.RefillContainerInteraction;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.ports.game.LandGate;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.joml.Vector3i;
import org.junit.jupiter.api.Test;

class HytaleLandGateTest {

    private final RecordingLog log = new RecordingLog();

    @Test
    void aLargeBlockCountsInEveryChunkItReachesInto() {
        RotatedVariantBoxes threeWide = new RotatedVariantBoxes(new Box[] {new Box(0, 0, 0, 3, 1, 1)});

        assertThat(HytaleLandGate.spots("default", new Vector3i(30, 64, 5), threeWide))
                .containsExactlyInAnyOrder(new ChunkSpot("default", 0, 0), new ChunkSpot("default", 1, 0));
        assertThat(HytaleLandGate.spots("default", new Vector3i(-3, 64, -1), threeWide))
                .containsExactly(new ChunkSpot("default", -1, -1));
        assertThat(HytaleLandGate.spots("default", new Vector3i(-2, 64, -1), threeWide))
                .containsExactlyInAnyOrder(new ChunkSpot("default", -1, -1), new ChunkSpot("default", 0, -1));
    }

    @Test
    void whatPoursTakesTillsOrHarvestsChangesTheLand() {
        assertThat(List.of(
                        PlaceFluidInteraction.class,
                        RefillContainerInteraction.class,
                        ChangeBlockInteraction.class,
                        CycleBlockGroupInteraction.class,
                        HarvestCropInteraction.class,
                        FertilizeSoilInteraction.class,
                        UseWateringCanInteraction.class,
                        ChangeFarmingStageInteraction.class))
                .allMatch(HytaleLandGate::changesLand);
    }

    @Test
    void doorsAndLampsAreOnlyUsed() {
        assertThat(HytaleLandGate.changesLand(ChangeStateInteraction.class)).isFalse();
        assertThat(HytaleLandGate.changesLand(UseBlockInteraction.class)).isFalse();
    }

    @Test
    void theChainIsOnlyReadWhereSomethingWouldBeRefused() {
        ChunkSpot spot = new ChunkSpot("default", 0, 0);
        List<String> asked = new ArrayList<>();
        BooleanSupplier walk = () -> asked.add("walk");

        assertThat(HytaleLandGate.mayStart(rules(false, asked), Optional.empty(), Set.of(spot), walk))
                .isTrue();
        assertThat(asked).containsExactly("near");

        asked.clear();
        assertThat(HytaleLandGate.mayStart(rules(true, asked), Optional.empty(), Set.of(spot), walk))
                .isFalse();
        assertThat(asked).containsExactly("near", "walk", "refuse");
    }

    private static LandGate.Rules rules(boolean refusing, List<String> asked) {
        return new LandGate.Rules() {
            @Override
            public boolean wouldRefuse(Optional<PlayerId> player, Set<ChunkSpot> spots) {
                asked.add("near");
                return refusing;
            }

            @Override
            public boolean mayChange(Optional<PlayerId> player, Set<ChunkSpot> spots) {
                asked.add("refuse");
                return !refusing;
            }

            @Override
            public boolean mayUse(PlayerId player, ChunkSpot spot) {
                return true;
            }
        };
    }

    @Test
    void aFailingQuestionRefusesAndIsLogged() {
        assertThat(HytaleLandGate.ask(log, () -> true)).isTrue();
        assertThat(log.lines).isEmpty();

        assertThat(HytaleLandGate.ask(log, () -> {
                    throw new IllegalStateException("broken");
                }))
                .isFalse();
        assertThat(log.lines).anyMatch(line -> line.contains("claim"));
    }

    @Test
    void weAnswerAfterOtherModsMayHaveMovedTheBlock() {
        ISystem<EntityStore> ours = new HytaleLandGate.BreakSystem(null, log);
        ISystem<EntityStore> otherMod = new OtherModsBreakSystem();

        assertThat(sorted(List.of(ours, otherMod))).containsExactly(otherMod, ours);
        assertThat(sorted(List.of(otherMod, ours))).containsExactly(otherMod, ours);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<ISystem<EntityStore>> sorted(List<ISystem<EntityStore>> systems) {
        DependencyGraph<EntityStore> graph = new DependencyGraph<>(systems.toArray(ISystem[]::new));
        graph.resolveEdges(null);
        ISystem<EntityStore>[] sorted = new ISystem[systems.size()];
        graph.sort(sorted);
        return List.of(sorted);
    }

    private static final class OtherModsBreakSystem extends EntityEventSystem<EntityStore, BreakBlockEvent> {

        OtherModsBreakSystem() {
            super(BreakBlockEvent.class);
        }

        @Override
        public Query<EntityStore> getQuery() {
            return Query.any();
        }

        @Override
        public void handle(
                int index,
                ArchetypeChunk<EntityStore> chunk,
                Store<EntityStore> store,
                CommandBuffer<EntityStore> commands,
                BreakBlockEvent event) {}
    }
}
