package net.ofatech.controlcore.infrastructure.platforms.hytale.blocks;

import com.hypixel.hytale.builtin.adventure.farming.states.FarmingBlock;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.asset.type.blockhitbox.BlockBoundingBoxes;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockGathering;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.RotationTuple;
import com.hypixel.hytale.server.core.blocktype.component.BlockPhysics;
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.DamageBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.PlaceBlockEvent;
import com.hypixel.hytale.server.core.modules.block.BlockModule;
import com.hypixel.hytale.server.core.modules.interaction.BlockHarvestUtils;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.SetBlockSettings;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockComponentSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.connectedblocks.ConnectedBlocksUtil;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.FillerBlockUtil;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockChange;
import net.ofatech.controlcore.domain.model.block.BlockDrop;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.ports.game.WorldBlocks;
import org.joml.Vector3i;

/** Every guess about how Hytale 0.8.3 reads and changes blocks. See docs/in-game-checks.md. */
public final class HytaleWorldBlocks implements WorldBlocks {

    @Override
    @SuppressWarnings("deprecation") // the game offers no other way to ask
    public boolean isOnThread(String world) {
        World found = Universe.get().getWorld(world);
        // Inside a tick system the game does not let blocks with a state come or go.
        return found != null
                && found.isInThread()
                && !found.getChunkStore().getStore().isProcessing()
                && !found.getEntityStore().getStore().isProcessing();
    }

    @Override
    public boolean exists(String world) {
        return Universe.get().getWorld(world) != null;
    }

    @Override
    public long tick(String world) {
        return world(world).getTick();
    }

    @Override
    public boolean isHere(PlayerId player, String world) {
        return body(player, world(world)).isPresent();
    }

    @Override
    public boolean isLoaded(BlockSpot at) {
        return section(at) != null;
    }

    @Override
    public Optional<Standing> at(BlockSpot at) {
        BlockSection section = blocks(at);
        if (section == null || section.get(at.x(), at.y(), at.z()) == BlockType.EMPTY_ID) {
            return Optional.empty();
        }
        int filler = section.getFiller(at.x(), at.y(), at.z());
        BlockSpot origin = new BlockSpot(
                at.world(),
                at.x() - FillerBlockUtil.unpackX(filler),
                at.y() - FillerBlockUtil.unpackY(filler),
                at.z() - FillerBlockUtil.unpackZ(filler));
        BlockSection home = blocks(origin);
        BlockType type =
                home == null ? null : BlockType.getAssetMap().getAsset(home.get(origin.x(), origin.y(), origin.z()));
        if (type == null) {
            return Optional.empty();
        }
        int rotation = home.getRotationIndex(origin.x(), origin.y(), origin.z());
        return Optional.of(
                new Standing(type.getId(), rotation, origin, cells(origin, type, rotation), hasState(origin)));
    }

    @Override
    public Optional<Set<BlockSpot>> cells(BlockSpot at, String blockId, int rotation) {
        BlockType type = BlockType.getAssetMap().getAsset(blockId);
        if (type == null || blockId.equals(BlockType.EMPTY_KEY) || rotation < 0) {
            return Optional.empty();
        }
        return rotation < RotationTuple.VALUES.length ? Optional.of(cells(at, type, rotation)) : Optional.empty();
    }

    @Override
    public boolean isFree(BlockSpot at, String blockId, int rotation) {
        BlockType type = BlockType.getAssetMap().getAsset(blockId);
        BlockSection section = blocks(at);
        if (type == null
                || section == null
                || !cells(at, type, rotation).stream().allMatch(this::isLoaded)) {
            return false;
        }
        ChunkStore grid = world(at.world()).getChunkStore();
        return BlockOperations.testPlaceBlock(grid.getStore(), grid, section, at.x(), at.y(), at.z(), type, rotation);
    }

    @Override
    public boolean othersAllow(BlockChange change, int rotation, Optional<PlayerId> as) {
        BlockSpot at = change.at();
        World world = world(at.world());
        ChunkStore grid = world.getChunkStore();
        var entities = world.getEntityStore().getStore();
        var rules = world.getGameplayConfig().getWorldConfig();
        boolean breaking = change.kind() == BlockChange.Kind.BREAK;
        BlockType type =
                change.blockId().isEmpty() ? null : BlockType.getAssetMap().getAsset(change.blockId());
        // The same things a hand can't do here.
        if (breaking
                ? type == null || unbreakable(type.getGathering()) || !rules.isBlockBreakingAllowed(type)
                : !rules.isBlockPlacementAllowed()) {
            return false;
        }
        Vector3i target = new Vector3i(at.x(), at.y(), at.z());
        Optional<Ref<EntityStore>> body = as.flatMap(player -> body(player, world));
        if (body.isPresent() && breaking) {
            var event = new BreakBlockEvent(grid, null, target, type);
            entities.invoke(body.get(), event);
            return !event.isCancelled() && moved(event.getTargetBlock(), at);
        }
        if (body.isPresent()) {
            var event = new PlaceBlockEvent(grid, null, target, RotationTuple.get(rotation));
            entities.invoke(body.get(), event);
            return !event.isCancelled()
                    && moved(event.getTargetBlock(), at)
                    && event.getRotation().index() == rotation;
        }
        // Without a player the game has no event to ask about placing.
        if (!breaking) {
            return true;
        }
        var event = new DamageBlockEvent(grid, null, target, type, 1F, 1F);
        entities.invoke(event);
        return !event.isCancelled() && moved(event.getTargetBlock(), at);
    }

    // Portals and the like carry gathering data, but of a kind no tool gathers.
    static boolean unbreakable(BlockGathering gathering) {
        return gathering == null
                || gathering.getBreaking() != null
                        && "Unbreakable".equals(gathering.getBreaking().getGatherType());
    }

    @Override
    public List<BlockDrop> roll(Standing block) {
        BlockType type = BlockType.getAssetMap().getAsset(block.id());
        BlockGathering gathering = type.getGathering();
        int quantity = 1;
        String itemId = null;
        String dropListId = null;
        if (gathering != null && !(gathering.shouldUseDefaultDropWhenPlaced() && isDeco(block.origin()))) {
            var breaking = gathering.getBreaking();
            var soft = gathering.getSoft();
            var harvest = gathering.getHarvest();
            if (breaking != null) {
                quantity = breaking.getQuantity();
                itemId = breaking.getItemId();
                dropListId = breaking.getDropListId();
            } else if (soft != null) {
                itemId = soft.getItemId();
                dropListId = soft.getDropListId();
            } else if (harvest != null) {
                itemId = harvest.getItemId();
                dropListId = harvest.getDropListId();
            }
        }
        return BlockHarvestUtils.getDrops(type, quantity, itemId, dropListId).stream()
                .filter(stack -> !stack.isEmpty())
                .map(stack -> new BlockDrop(stack.getItemId(), stack.getQuantity()))
                .toList();
    }

    @Override
    public boolean remove(Standing block) {
        return set(block.origin(), BlockType.EMPTY, RotationTuple.NONE_INDEX);
    }

    @Override
    public boolean place(BlockSpot at, String blockId, int rotation) {
        BlockType type = BlockType.getAssetMap().getAsset(blockId);
        if (!set(at, type, rotation)) {
            return false;
        }
        // Otherwise a placed block would give what a natural one gives.
        if (type.canBePlacedAsDeco()) {
            var store = world(at.world()).getChunkStore().getStore();
            BlockPhysics.markDeco(store, section(at), at.x(), at.y(), at.z());
        }
        return true;
    }

    private boolean set(BlockSpot at, BlockType type, int rotation) {
        ChunkStore grid = world(at.world()).getChunkStore();
        Ref<ChunkStore> section = section(at);
        int id = BlockType.getAssetMap().getIndex(type.getId());
        boolean changed = BlockOperations.setBlock(
                grid,
                section,
                at.x(),
                at.y(),
                at.z(),
                id,
                type,
                rotation,
                FillerBlockUtil.NO_FILLER,
                SetBlockSettings.PERFORM_BLOCK_UPDATE);
        if (changed) {
            ConnectedBlocksUtil.setConnectedBlockAndNotifyNeighbors(
                    grid,
                    id,
                    RotationTuple.get(rotation),
                    new Vector3i(),
                    new Vector3i(at.x(), at.y(), at.z()),
                    section,
                    blocks(at));
        }
        return changed;
    }

    private static boolean moved(Vector3i now, BlockSpot asked) {
        return now.x == asked.x() && now.y == asked.y() && now.z == asked.z();
    }

    private static World world(String name) {
        return Universe.get().getWorld(name);
    }

    private static Optional<Ref<EntityStore>> body(PlayerId player, World world) {
        PlayerRef found = Universe.get().getPlayer(player.value());
        Ref<EntityStore> ref = found == null ? null : found.getReference();
        boolean here = ref != null
                && ref.isValid()
                && ref.getStore() == world.getEntityStore().getStore();
        return here ? Optional.of(ref) : Optional.empty();
    }

    private static Ref<ChunkStore> section(BlockSpot at) {
        Ref<ChunkStore> ref = world(at.world()).getChunkStore().getChunkSectionReferenceAtBlock(at.x(), at.y(), at.z());
        return ref == null || !ref.isValid() ? null : ref;
    }

    private static BlockSection blocks(BlockSpot at) {
        Ref<ChunkStore> ref = section(at);
        return ref == null ? null : ref.getStore().getComponent(ref, BlockSection.getComponentType());
    }

    // Another mod's state may hold items or energy we cannot see, so only a growing crop's own is let through.
    static <T> boolean isCropOnly(Archetype<T> state, ComponentType<T, ?> crop, ComponentType<T, ?> position) {
        for (int i = state.getMinIndex(); i < state.length(); i++) {
            ComponentType<T, ?> part = state.get(i);
            if (part != null && !part.equals(crop) && !part.equals(position)) {
                return false;
            }
        }
        return state.contains(crop);
    }

    private static boolean hasState(BlockSpot at) {
        Ref<ChunkStore> ref = section(at);
        BlockComponentSection states = ref.getStore().getComponent(ref, BlockComponentSection.getComponentType());
        int index = ChunkUtil.indexBlock(at.x(), at.y(), at.z());
        if (states == null) {
            return false;
        }
        Ref<ChunkStore> entity = states.getBlockReference(index);
        Holder<ChunkStore> stored = states.getBlockHolder(index);
        Archetype<ChunkStore> state =
                entity != null ? entity.getStore().getArchetype(entity) : stored == null ? null : stored.getArchetype();
        return state != null
                && !isCropOnly(state, FarmingBlock.getComponentType(), BlockModule.BlockStateInfo.getComponentType());
    }

    private static boolean isDeco(BlockSpot at) {
        Ref<ChunkStore> ref = section(at);
        var physics = ref.getStore().getComponent(ref, BlockPhysics.getComponentType());
        return physics != null && physics.isDeco(at.x(), at.y(), at.z());
    }

    private static Set<BlockSpot> cells(BlockSpot at, BlockType type, int rotation) {
        BlockBoundingBoxes boxes = BlockBoundingBoxes.getAssetMap().getAsset(type.getHitboxTypeIndex());
        if (boxes == null) {
            return Set.of(at);
        }
        Set<BlockSpot> cells = new HashSet<>();
        FillerBlockUtil.forEachFillerBlock(
                boxes.get(rotation),
                (x, y, z) -> cells.add(new BlockSpot(at.world(), at.x() + x, at.y() + y, at.z() + z)));
        return cells;
    }
}
