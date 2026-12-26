package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.builtin.mounts.MountPlugin;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.protocol.BlockMaterial;
import com.hypixel.hytale.protocol.GameMode;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.protocol.packets.connection.PongType;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.fluid.Fluid;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.io.ConnectionRegistry;
import com.hypixel.hytale.server.core.io.PacketHandler;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.accessor.SectionReader;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.players.Footing;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldAnswer;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldTasks;
import org.joml.Vector3d;

public final class HytalePlayerAdmin implements PlayerAdmin {

    private static final int WORLD_ANSWER_SECONDS = 10;

    private static final double DRIFT_ALLOWED = 1.0;

    private final Log log;
    private final InventoryWindows windows = new InventoryWindows();

    public HytalePlayerAdmin(Log log) {
        this.log = log;
    }

    @Override
    public OptionalInt ping(PlayerId player) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        if (playerRef == null || playerRef.getPacketHandler() == null) {
            return OptionalInt.empty();
        }
        try {
            PacketHandler.PingInfo info = playerRef.getPacketHandler().getPingInfo(PongType.Raw);
            if (info == null) {
                return OptionalInt.empty();
            }
            double average = info.getPingMetricSet().getAverage(PacketHandler.PingInfo.ONE_SECOND_INDEX);
            if (Double.isNaN(average) || average <= 0) {
                return OptionalInt.empty();
            }
            double millis = average * PacketHandler.PingInfo.TIME_UNIT.toNanos(1) / 1_000_000d;
            return OptionalInt.of((int) Math.round(millis));
        } catch (RuntimeException e) {
            log.warn("Could not read the ping of " + playerRef.getUsername() + ": " + e);
            return OptionalInt.empty();
        }
    }

    @Override
    public boolean kick(PlayerId player, String reason) {
        try {
            return ConnectionRegistry.get().disconnect(player.value(), Message.raw(reason)) > 0;
        } catch (RuntimeException e) {
            log.error("Could not kick " + player, e);
            return false;
        }
    }

    @Override
    public CompletableFuture<Optional<String>> gameMode(PlayerId player) {
        CompletableFuture<Optional<String>> done = new CompletableFuture<>();
        onWorldThread(player, "read the game mode of", done, Optional.empty(), (ref, store) -> {
            Player found = store.getComponent(ref, Player.getComponentType());
            done.complete(Optional.ofNullable(found)
                    .map(Player::getGameMode)
                    .map(mode -> mode == GameMode.Creative ? CREATIVE : ADVENTURE));
        });
        return done;
    }

    @Override
    public CompletableFuture<Boolean> setGameMode(PlayerId player, String mode) {
        GameMode target = CREATIVE.equals(mode) ? GameMode.Creative : GameMode.Adventure;
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        onWorldThread(player, "change the game mode of", done, false, (ref, store) -> {
            Player.setGameMode(ref, target, store);
            done.complete(true);
        });
        return done;
    }

    @Override
    public CompletableFuture<Boolean> teleport(PlayerId player, PlayerId to) {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        if (Universe.get().getPlayer(player.value()) == null) {
            done.complete(false);
            return done;
        }
        onWorldThread(to, "read the position of", done, false, (targetRef, targetStore) -> {
            TransformComponent transform = targetStore.getComponent(targetRef, TransformComponent.getComponentType());
            if (transform == null) {
                done.complete(false);
                return;
            }
            World targetWorld = targetStore.getExternalData().getWorld();
            Transform destination = transform.getTransform().clone();
            onWorldThread(player, "teleport", done, false, (moverRef, moverStore) -> {
                moverStore.addComponent(
                        moverRef, Teleport.getComponentType(), Teleport.createForPlayer(targetWorld, destination));
                done.complete(true);
            });
        });
        return done;
    }

    @Override
    public CompletableFuture<Optional<List<Section>>> sections(PlayerId player) {
        CompletableFuture<Optional<List<Section>>> done = new CompletableFuture<>();
        onWorldThread(player, "read the inventory of", done, Optional.empty(), (ref, store) -> {
            List<Section> read = new ArrayList<>();
            Map<String, InventoryComponent> sections = new LinkedHashMap<>();
            sections.put("hotbar", store.getComponent(ref, InventoryComponent.Hotbar.getComponentType()));
            sections.put("storage", store.getComponent(ref, InventoryComponent.Storage.getComponentType()));
            sections.put("armor", store.getComponent(ref, InventoryComponent.Armor.getComponentType()));
            sections.put("utility", store.getComponent(ref, InventoryComponent.Utility.getComponentType()));
            sections.put("tools", store.getComponent(ref, InventoryComponent.Tool.getComponentType()));
            sections.put("backpack", store.getComponent(ref, InventoryComponent.Backpack.getComponentType()));
            sections.forEach((section, component) -> {
                if (component != null && component.getInventory() != null) {
                    List<Item> items = new ArrayList<>();
                    component.getInventory().forEach((slot, stack) -> {
                        if (stack != null && !stack.isEmpty() && stack.getItemId() != null) {
                            items.add(new Item(section, slot, stack.getItemId(), stack.getQuantity()));
                        }
                    });
                    read.add(new Section(section, component.getInventory().getCapacity(), items));
                }
            });
            done.complete(Optional.of(List.copyOf(read)));
        });
        return done;
    }

    @Override
    public CompletableFuture<Look> openInventory(PlayerId viewer, PlayerId owner) {
        CompletableFuture<Look> done = new CompletableFuture<>();
        onWorldThread(
                viewer,
                "open an inventory for",
                done,
                Look.FAILED,
                (ref, store) -> done.complete(windows.open(viewer, ref, store, owner)));
        return done;
    }

    @Override
    public void closeInventories(PlayerId player) {
        windows.closeFor(player);
    }

    @Override
    public void stopLooking(PlayerId viewer) {
        windows.stopLooking(viewer);
    }

    @Override
    public Map<PlayerId, PlayerId> openInventories() {
        return windows.looks();
    }

    @Override
    public CompletableFuture<Optional<Spot>> spot(PlayerId player) {
        CompletableFuture<Optional<Spot>> done = new CompletableFuture<>();
        onWorldThread(player, "read the position of", done, Optional.empty(), (ref, store) -> {
            TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
            if (transform == null) {
                done.complete(Optional.empty());
                return;
            }
            Vector3d position = transform.getPosition();
            done.complete(Optional.of(
                    new Spot(store.getExternalData().getWorld().getName(), position.x, position.y, position.z)));
        });
        return done;
    }

    @Override
    public CompletableFuture<Optional<Stance>> stance(PlayerId player) {
        CompletableFuture<Optional<Stance>> done = new CompletableFuture<>();
        onWorldThread(player, "read the stance of", done, Optional.empty(), (ref, store) -> {
            TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
            if (transform == null) {
                done.complete(Optional.empty());
                return;
            }
            World world = store.getExternalData().getWorld();
            Vector3d position = transform.getPosition();
            boolean dead = store.getComponent(ref, DeathComponent.getComponentType()) != null;
            MovementStatesComponent movement = store.getComponent(ref, MovementStatesComponent.getComponentType());
            done.complete(Optional.of(new Stance(
                    new Spot(world.getName(), position.x, position.y, position.z),
                    dead,
                    movement != null && onFoot(movement.getMovementStates()) && firm(world, position),
                    mounted(ref, store))));
        });
        return done;
    }

    @Override
    public CompletableFuture<Boolean> teleportTo(PlayerId player, Spot spot, BooleanSupplier claim) {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        onWorldThread(player, "teleport", done, false, (ref, store) -> {
            TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
            World here = store.getExternalData().getWorld();
            // Dead or mounted is looked at again in the task that moves, so nothing can come in between.
            if (transform == null
                    || !here.getName().equals(spot.world())
                    || store.getComponent(ref, DeathComponent.getComponentType()) != null
                    || mounted(ref, store)
                    // Asked last: once claimed, the service no longer gives up on this move.
                    || !claim.getAsBoolean()) {
                done.complete(false);
                return;
            }
            Transform destination = transform.getTransform().clone();
            destination.getPosition().set(spot.x(), spot.y(), spot.z());
            store.addComponent(ref, Teleport.getComponentType(), Teleport.createForPlayer(here, destination));
            done.complete(true);
        });
        return done;
    }

    /** Seats and boats mark the player; a ridden creature is only named on the player. */
    private static boolean mounted(Ref<EntityStore> ref, Store<EntityStore> store) {
        Player player = store.getComponent(ref, Player.getComponentType());
        return player != null && player.getMountEntityId() != 0
                || MountPlugin.getInstance() != null
                        && store.getComponent(ref, MountedComponent.getComponentType()) != null;
    }

    /** The client's word, so it only ever refuses. */
    private static boolean onFoot(MovementStates states) {
        return states.onGround
                && !(states.flying
                        || states.falling
                        || states.fallingFar
                        || states.gliding
                        || states.swimming
                        || states.climbing
                        || states.inFluid
                        || states.mounting
                        || states.passenger);
    }

    /** The server's own look at the blocks. Nothing is loaded: what is not in memory cannot be told. */
    private static boolean firm(World world, Vector3d feet) {
        SectionReader blocks = new SectionReader(world.getChunkStore());
        return Footing.safe(
                (x, y, z) -> {
                    if (!blocks.hasStorageInMemory(x, y, z)) {
                        return Optional.empty();
                    }
                    BlockType block = BlockType.getAssetMap().getAsset(blocks.getBlock(x, y, z));
                    int fluid = blocks.getFluidId(x, y, z);
                    return Optional.ofNullable(block)
                            .map(type -> new Footing.Cell(
                                    type.getMaterial() == BlockMaterial.Solid,
                                    fluid != Fluid.EMPTY_ID,
                                    type.getDamageToEntities() > 0));
                },
                feet.x,
                feet.y,
                feet.z);
    }

    @Override
    public CompletableFuture<Boolean> keepAt(PlayerId player, Spot spot) {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        onWorldThread(player, "hold in place", done, false, (ref, store) -> {
            TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
            World here = store.getExternalData().getWorld();
            if (transform == null) {
                done.complete(false);
                return;
            }
            Vector3d position = transform.getPosition();
            double dx = position.x - spot.x();
            double dy = position.y - spot.y();
            double dz = position.z - spot.z();
            boolean moved =
                    !here.getName().equals(spot.world()) || dx * dx + dy * dy + dz * dz > DRIFT_ALLOWED * DRIFT_ALLOWED;
            if (!moved) {
                done.complete(false);
                return;
            }
            World target = Universe.get().getWorld(spot.world());
            if (target == null) {
                done.complete(false);
                return;
            }
            Transform back = transform.getTransform().clone();
            back.getPosition().set(spot.x(), spot.y(), spot.z());
            store.addComponent(ref, Teleport.getComponentType(), Teleport.createForPlayer(target, back));
            done.complete(true);
        });
        return done;
    }

    <T> void onWorldThread(
            PlayerId player,
            String doing,
            CompletableFuture<T> done,
            T whenMissing,
            BiConsumer<Ref<EntityStore>, Store<EntityStore>> work) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> ref = playerRef == null ? null : playerRef.getReference();
        if (ref == null || !ref.isValid()) {
            done.complete(whenMissing);
            return;
        }
        Store<EntityStore> store = ref.getStore();
        World world = store.getExternalData().getWorld();
        // A closing world can take a task and drop it, so the answer has a last moment of its own. One that has not
        // started by then never runs; one that started is waited for, and some of them answer later, through
        // something that may never answer, so that wait is bounded once the work has returned.
        Duration wait = Duration.ofSeconds(WORLD_ANSWER_SECONDS);
        WorldAnswer<T> answer = WorldAnswer.over(done, wait, whenMissing);
        Runnable task = () -> {
            if (!answer.start()) {
                return;
            }
            try {
                if (!ref.isValid()) {
                    done.complete(whenMissing);
                    return;
                }
                work.accept(ref, store);
                answer.answerWithin(wait, whenMissing);
            } catch (Throwable e) {
                log.error("Could not " + doing + " " + playerRef.getUsername(), e);
                Failures.throwIfFatal(e);
                done.complete(whenMissing);
            }
        };
        if (world.isInThread()) {
            task.run();
        } else {
            // completeAsync: what waits for the answer must not run on a closing world's thread.
            if (!WorldTasks.run(world, task, () -> answer.dropped(whenMissing), log)) {
                answer.giveUp(whenMissing);
            }
        }
    }
}
