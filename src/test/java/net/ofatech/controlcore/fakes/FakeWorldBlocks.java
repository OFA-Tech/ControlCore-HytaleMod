package net.ofatech.controlcore.fakes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockChange;
import net.ofatech.controlcore.domain.model.block.BlockDrop;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.ports.game.WorldBlocks;

public final class FakeWorldBlocks implements WorldBlocks {

    public static final String WIDE = "Test_Wide";

    public final Map<BlockSpot, Standing> blocks = new HashMap<>();
    public final Set<PlayerId> elsewhere = new HashSet<>();
    public final List<Optional<PlayerId>> askedAs = new ArrayList<>();
    public BiPredicate<BlockChange, Optional<PlayerId>> listener = (change, as) -> true;
    public final Set<String> gone = new HashSet<>();
    public boolean onThread = true;
    public boolean loaded = true;
    public boolean works = true;
    public long tick;
    public int rolls;
    public int askedRotation;

    public void put(BlockSpot at, String id) {
        blocks.put(at, new Standing(id, 0, at, cellsOf(at, id), false));
    }

    public void putChest(BlockSpot at) {
        blocks.put(at, new Standing("Test_Chest", 0, at, Set.of(at), true));
    }

    private static Set<BlockSpot> cellsOf(BlockSpot at, String id) {
        return id.equals(WIDE) ? Set.of(at, new BlockSpot(at.world(), at.x() + 1, at.y(), at.z())) : Set.of(at);
    }

    @Override
    public boolean isOnThread(String world) {
        return onThread;
    }

    @Override
    public boolean exists(String world) {
        return !gone.contains(world);
    }

    @Override
    public long tick(String world) {
        return tick;
    }

    @Override
    public boolean isHere(PlayerId player, String world) {
        return !elsewhere.contains(player);
    }

    @Override
    public boolean isLoaded(BlockSpot at) {
        return loaded;
    }

    @Override
    public Optional<Standing> at(BlockSpot at) {
        return Optional.ofNullable(blocks.get(at));
    }

    @Override
    public Optional<Set<BlockSpot>> cells(BlockSpot at, String blockId, int rotation) {
        return blockId.startsWith("Test_") ? Optional.of(cellsOf(at, blockId)) : Optional.empty();
    }

    @Override
    public boolean isFree(BlockSpot at, String blockId, int rotation) {
        return cellsOf(at, blockId).stream().noneMatch(blocks::containsKey);
    }

    @Override
    public boolean othersAllow(BlockChange change, int rotation, Optional<PlayerId> as) {
        askedRotation = rotation;
        askedAs.add(as);
        return listener.test(change, as);
    }

    @Override
    public List<BlockDrop> roll(Standing block) {
        rolls++;
        return List.of(new BlockDrop(block.id(), rolls));
    }

    @Override
    public boolean remove(Standing block) {
        return works && blocks.remove(block.origin()) != null;
    }

    @Override
    public boolean place(BlockSpot at, String blockId, int rotation) {
        if (works) {
            put(at, blockId);
        }
        return works;
    }
}
