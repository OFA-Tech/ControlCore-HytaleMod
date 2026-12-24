package net.ofatech.controlcore.infrastructure.platforms.hytale.event;

import com.hypixel.hytale.builtin.adventure.farming.interactions.ChangeFarmingStageInteraction;
import com.hypixel.hytale.builtin.adventure.farming.interactions.FertilizeSoilInteraction;
import com.hypixel.hytale.builtin.adventure.farming.interactions.HarvestCropInteraction;
import com.hypixel.hytale.builtin.adventure.farming.interactions.UseWateringCanInteraction;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.RootDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.component.system.ICancellableEcsEvent;
import com.hypixel.hytale.component.system.WorldEventSystem;
import com.hypixel.hytale.protocol.GameMode;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.asset.type.blockhitbox.BlockBoundingBoxes;
import com.hypixel.hytale.server.core.asset.type.blockhitbox.BlockBoundingBoxes.RotatedVariantBoxes;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.InteractionContext;
import com.hypixel.hytale.server.core.entity.InteractionManager;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.DamageBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.PlaceBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.UseBlockEvent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.interaction.event.InteractionChainStartEvent;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.InteractionConfiguration;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.RootInteraction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.client.ChangeBlockInteraction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.client.CycleBlockGroupInteraction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.client.PlaceFluidInteraction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.data.ListCollector;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.server.RefillContainerInteraction;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkGrid;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.FillerBlockUtil;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.ports.game.LandGate;
import net.ofatech.controlcore.domain.ports.system.Log;
import org.joml.Vector3d;
import org.joml.Vector3i;

public final class HytaleLandGate implements LandGate {

    // The game sends no block event for these.
    private static final List<Class<? extends Interaction>> CHANGING = List.of(
            PlaceFluidInteraction.class,
            RefillContainerInteraction.class,
            ChangeBlockInteraction.class,
            CycleBlockGroupInteraction.class,
            HarvestCropInteraction.class,
            FertilizeSoilInteraction.class,
            UseWateringCanInteraction.class,
            ChangeFarmingStageInteraction.class);

    // An interaction can lead back to itself, and the game's walk does not notice.
    private static final int DEEPEST = 200;

    private static final int MOST_STEPS = 20_000;

    // Another mod may still move the block or refuse.
    private static final Set<Dependency<EntityStore>> LAST = RootDependency.lastSet();

    private final ComponentRegistryProxy<EntityStore> entities;
    private final Log log;

    public HytaleLandGate(ComponentRegistryProxy<EntityStore> entities, Log log) {
        this.entities = entities;
        this.log = log;
    }

    @Override
    public void listen(Rules rules) {
        entities.registerSystem(new BreakSystem(rules, log));
        entities.registerSystem(new DamageSystem(rules, log));
        entities.registerSystem(new NobodysDamageSystem(rules, log));
        entities.registerSystem(new PlaceSystem(rules, log));
        entities.registerSystem(new UseSystem(rules, log));
        entities.registerSystem(new StartSystem(rules, log));
    }

    static boolean ask(Log log, BooleanSupplier question) {
        try {
            return question.getAsBoolean();
        } catch (RuntimeException e) {
            log.error("Could not ask the claims about a block; refused", e);
            return false;
        }
    }

    static boolean changesLand(Class<? extends Interaction> interaction) {
        return CHANGING.stream().anyMatch(changing -> changing.isAssignableFrom(interaction));
    }

    static Set<ChunkSpot> spots(String world, Vector3i origin, RotatedVariantBoxes boxes) {
        Set<ChunkSpot> spots = new HashSet<>();
        FillerBlockUtil.forEachFillerBlock(
                boxes, (x, y, z) -> spots.add(ChunkSpot.ofBlock(world, origin.x + x, origin.z + z)));
        return spots;
    }

    private static Set<ChunkSpot> spots(ChunkGrid grid, Vector3i origin, BlockType type, int rotation) {
        // A moving grid counts its blocks from its own corner, so they are nobody's land.
        if (!grid.isMainChunkGrid()) {
            return Set.of();
        }
        String world = grid.getWorld().getName();
        BlockBoundingBoxes boxes =
                type == null ? null : BlockBoundingBoxes.getAssetMap().getAsset(type.getHitboxTypeIndex());
        return boxes == null
                ? Set.of(ChunkSpot.ofBlock(world, origin.x, origin.z))
                : spots(world, origin, boxes.get(rotation));
    }

    /** The chunks of the block that is there now, also when {@code target} is only a part of it. */
    private static Set<ChunkSpot> spots(ChunkGrid grid, Vector3i target) {
        BlockSection section = section(grid, target);
        if (section == null) {
            return spots(grid, target, null, 0);
        }
        int filler = section.getFiller(target.x, target.y, target.z);
        Vector3i origin = new Vector3i(target)
                .sub(FillerBlockUtil.unpackX(filler), FillerBlockUtil.unpackY(filler), FillerBlockUtil.unpackZ(filler));
        BlockSection home = section(grid, origin);
        if (home == null) {
            return spots(grid, target, null, 0);
        }
        BlockType type = BlockType.getAssetMap().getAsset(home.get(origin.x, origin.y, origin.z));
        return spots(grid, origin, type, home.getRotationIndex(origin.x, origin.y, origin.z));
    }

    private static BlockSection section(ChunkGrid grid, Vector3i block) {
        var ref = grid.getChunkSectionReferenceAtBlock(block.x, block.y, block.z);
        return ref == null || !ref.isValid() ? null : ref.getStore().getComponent(ref, BlockSection.getComponentType());
    }

    private static boolean changesLand(RootInteraction root, InteractionType type, InteractionContext context) {
        LandChanges found = new LandChanges();
        try {
            InteractionManager.walkChain(found, type, context, root);
        } catch (EndlessChain e) {
            return true;
        }
        return found.getList().contains(true);
    }

    private static final class LandChanges extends ListCollector<Boolean> {

        private int depth;
        private int steps;

        LandChanges() {
            super((tag, context, interaction) -> changesLand(interaction.getClass()));
        }

        @Override
        public void into(InteractionContext context, Interaction interaction) {
            if (++depth > DEEPEST || ++steps > MOST_STEPS) {
                throw new EndlessChain();
            }
        }

        @Override
        public void outof() {
            depth--;
        }
    }

    private static final class EndlessChain extends RuntimeException {

        private static final long serialVersionUID = 1L;

        EndlessChain() {
            super(null, null, false, false);
        }
    }

    private static void refuseUnless(Log log, ICancellableEcsEvent event, BooleanSupplier question) {
        if (!ask(log, question)) {
            event.setCancelled(true);
        }
    }

    private static Optional<PlayerId> player(int index, ArchetypeChunk<EntityStore> chunk) {
        PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
        return Optional.ofNullable(player).map(ref -> PlayerId.of(ref.getUuid()));
    }

    private static boolean mayPlace(Rules rules, Optional<PlayerId> player, PlaceBlockEvent event) {
        ItemStack item = event.getItemInHand();
        String key = item == null ? null : item.getBlockKey();
        BlockType type = key == null ? null : BlockType.getAssetMap().getAsset(key);
        return rules.mayChange(
                player,
                spots(
                        event.getChunkGrid(),
                        event.getTargetBlock(),
                        type,
                        event.getRotation().index()));
    }

    private static boolean mayUse(Rules rules, Optional<PlayerId> player, UseBlockEvent.Pre event) {
        if (player.isEmpty()) {
            return true;
        }
        Set<ChunkSpot> spots = spots(event.getChunkGrid(), event.getTargetBlock());
        String id = event.getBlockType().getInteractions().get(event.getInteractionType());
        RootInteraction root = id == null ? null : RootInteraction.getAssetMap().getAsset(id);
        // Picking a ripe crop is a use for the game, but it takes the crop.
        if (root != null && changesLand(root, event.getInteractionType(), event.getContext())) {
            return rules.mayChange(player, spots);
        }
        return spots.stream().allMatch(spot -> rules.mayUse(player.get(), spot));
    }

    /** Buckets, hoes and the like. The block is not known yet, so everything within reach counts. */
    private static boolean mayStart(
            Rules rules,
            Optional<PlayerId> player,
            InteractionChainStartEvent event,
            int index,
            ArchetypeChunk<EntityStore> chunk) {
        if (player.isEmpty()) {
            return true;
        }
        BooleanSupplier changes =
                () -> changesLand(event.getChain().getInitialRootInteraction(), event.getType(), event.getContext());
        TransformComponent transform = chunk.getComponent(index, TransformComponent.getComponentType());
        if (transform == null) {
            return !changes.getAsBoolean();
        }
        Vector3d at = transform.getPosition();
        String world = chunk.getReferenceTo(index)
                .getStore()
                .getExternalData()
                .getWorld()
                .getName();
        Player body = chunk.getComponent(index, Player.getComponentType());
        GameMode mode = body == null ? GameMode.Creative : body.getGameMode();
        ItemStack held = event.getContext().getHeldItem();
        InteractionConfiguration reach =
                held == null ? InteractionConfiguration.DEFAULT : held.getItem().getInteractionConfig();
        return mayStart(rules, player, ChunkSpot.within(world, at.x, at.z, reach.getUseDistance(mode)), changes);
    }

    // Reading the chain is the dear part and this runs on every swing, so the claims are asked first.
    static boolean mayStart(Rules rules, Optional<PlayerId> player, Set<ChunkSpot> reach, BooleanSupplier changesLand) {
        return !rules.wouldRefuse(player, reach) || !changesLand.getAsBoolean() || rules.mayChange(player, reach);
    }

    static final class BreakSystem extends EntityEventSystem<EntityStore, BreakBlockEvent> {

        private final Rules rules;
        private final Log log;

        BreakSystem(Rules rules, Log log) {
            super(BreakBlockEvent.class);
            this.rules = rules;
            this.log = log;
        }

        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return LAST;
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
                BreakBlockEvent event) {
            refuseUnless(
                    log,
                    event,
                    () -> rules.mayChange(player(index, chunk), spots(event.getChunkGrid(), event.getTargetBlock())));
        }
    }

    static final class DamageSystem extends EntityEventSystem<EntityStore, DamageBlockEvent> {

        private final Rules rules;
        private final Log log;

        DamageSystem(Rules rules, Log log) {
            super(DamageBlockEvent.class);
            this.rules = rules;
            this.log = log;
        }

        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return LAST;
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
                DamageBlockEvent event) {
            refuseUnless(
                    log,
                    event,
                    () -> rules.mayChange(player(index, chunk), spots(event.getChunkGrid(), event.getTargetBlock())));
        }
    }

    /** An explosion nobody caused. */
    static final class NobodysDamageSystem extends WorldEventSystem<EntityStore, DamageBlockEvent> {

        private final Rules rules;
        private final Log log;

        NobodysDamageSystem(Rules rules, Log log) {
            super(DamageBlockEvent.class);
            this.rules = rules;
            this.log = log;
        }

        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return LAST;
        }

        @Override
        public void handle(Store<EntityStore> store, CommandBuffer<EntityStore> commands, DamageBlockEvent event) {
            refuseUnless(
                    log,
                    event,
                    () -> rules.mayChange(Optional.empty(), spots(event.getChunkGrid(), event.getTargetBlock())));
        }
    }

    static final class PlaceSystem extends EntityEventSystem<EntityStore, PlaceBlockEvent> {

        private final Rules rules;
        private final Log log;

        PlaceSystem(Rules rules, Log log) {
            super(PlaceBlockEvent.class);
            this.rules = rules;
            this.log = log;
        }

        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return LAST;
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
                PlaceBlockEvent event) {
            refuseUnless(log, event, () -> mayPlace(rules, player(index, chunk), event));
        }
    }

    static final class UseSystem extends EntityEventSystem<EntityStore, UseBlockEvent.Pre> {

        private final Rules rules;
        private final Log log;

        UseSystem(Rules rules, Log log) {
            super(UseBlockEvent.Pre.class);
            this.rules = rules;
            this.log = log;
        }

        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return LAST;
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
                UseBlockEvent.Pre event) {
            refuseUnless(log, event, () -> mayUse(rules, player(index, chunk), event));
        }
    }

    static final class StartSystem extends EntityEventSystem<EntityStore, InteractionChainStartEvent> {

        private final Rules rules;
        private final Log log;

        StartSystem(Rules rules, Log log) {
            super(InteractionChainStartEvent.class);
            this.rules = rules;
            this.log = log;
        }

        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return LAST;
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
                InteractionChainStartEvent event) {
            refuseUnless(log, event, () -> mayStart(rules, player(index, chunk), event, index, chunk));
        }
    }
}
