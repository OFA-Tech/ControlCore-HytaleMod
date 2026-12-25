package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.builtin.teleport.TeleportPlugin;
import com.hypixel.hytale.builtin.teleport.components.TeleportHistory;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.SpawnUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.WorldConfig;
import com.hypixel.hytale.server.core.universe.world.chunk.heightmap.HeightmapColumn;
import com.hypixel.hytale.server.core.universe.world.spawn.GlobalSpawnProvider;
import com.hypixel.hytale.server.core.universe.world.spawn.ISpawnProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldTasks;
import org.joml.Vector3d;

/**
 * The spawn of Hytale's worlds, kept in each world's config (builtin Teleport plugin's {@code /spawn}). A provider's
 * points are read with {@code getSpawnPoints}, which Hytale marks deprecated for providers that make points up as they
 * go, so every use of it stays in this class.
 */
@SuppressWarnings("deprecation")
public final class HytaleSpawns implements Spawns {

    private static final long WORLD_ANSWER_SECONDS = 10;

    private final HytalePlayerAdmin admin;
    private final Log log;

    public HytaleSpawns(HytalePlayerAdmin admin, Log log) {
        this.admin = admin;
        this.log = log;
    }

    @Override
    public boolean available() {
        return TeleportPlugin.get() != null;
    }

    @Override
    public List<String> worlds() {
        return new ArrayList<>(Universe.get().getWorlds().keySet());
    }

    @Override
    public Optional<Spawn> read(String world) {
        return Optional.ofNullable(Universe.get().getWorld(world)).map(HytaleSpawns::describe);
    }

    /** Reads the config's fields as they are; Hytale does not guard them, so a caller that must be exact is on the world's thread. */
    private static Spawn describe(World world) {
        ISpawnProvider provider = world.getWorldConfig().getSpawnProvider();
        Transform[] points = provider == null ? new Transform[0] : provider.getSpawnPoints();
        if (points == null || points.length == 0) {
            return new Spawn(world.getName(), 0, Double.NaN, Double.NaN, Double.NaN);
        }
        Vector3d at = points[0].getPosition();
        // Hytale marks a point whose height it has not found yet with this height; its own /spawn refuses it.
        double y = at.y() == HeightmapColumn.NO_HEIGHT ? Double.NaN : at.y();
        return new Spawn(world.getName(), points.length, at.x(), y, at.z());
    }

    @Override
    public CompletableFuture<Boolean> go(PlayerId player, String worldName) {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        admin.onWorldThread(player, "send to the spawn", done, false, (ref, store) -> {
            World target = Universe.get().getWorld(worldName);
            ISpawnProvider provider =
                    target == null ? null : target.getWorldConfig().getSpawnProvider();
            UUIDComponent uuid = store.getComponent(ref, UUIDComponent.getComponentType());
            TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
            HeadRotation head = store.getComponent(ref, HeadRotation.getComponentType());
            if (provider == null || uuid == null || transform == null || head == null) {
                done.complete(false);
                return;
            }
            World playerWorld = store.getExternalData().getWorld();
            Vector3d left = new Vector3d(transform.getPosition());
            Rotation3f leftFacing = new Rotation3f(head.getRotation());
            AtomicBoolean moved = new AtomicBoolean();
            // As /spawn does: the same call, and /back finds the place the player left.
            SpawnUtil.teleportWhenResolved(
                            provider.getSpawnPointAsync(target, uuid.getUuid()), ref, target, playerWorld, spawn -> {
                                store.ensureAndGetComponent(ref, TeleportHistory.getComponentType())
                                        .append(
                                                playerWorld,
                                                left,
                                                leftFacing,
                                                "World " + target.getName() + "'s spawn");
                                moved.set(true);
                            })
                    .whenComplete((ignored, failure) -> {
                        if (failure != null) {
                            log.warn("Could not send " + player + " to the spawn of " + worldName + ": "
                                    + Failures.withoutText(failure));
                        }
                        done.complete(failure == null && moved.get());
                    });
        });
        return done;
    }

    @Override
    public CompletableFuture<Optional<Changed>> setAt(PlayerId player) {
        CompletableFuture<Optional<Changed>> done = new CompletableFuture<>();
        admin.onWorldThread(player, "set the spawn at", done, Optional.empty(), (ref, store) -> {
            TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
            HeadRotation head = store.getComponent(ref, HeadRotation.getComponentType());
            if (transform == null || head == null) {
                done.complete(Optional.empty());
                return;
            }
            World world = store.getExternalData().getWorld();
            WorldConfig config = world.getWorldConfig();
            Spawn before = describe(world);
            Vector3d at = new Vector3d(transform.getPosition());
            // What /spawn set does, and markChanged as well: it is what makes Hytale write the config.
            config.setSpawnProvider(
                    new GlobalSpawnProvider(new Transform(new Vector3d(at), new Rotation3f(head.getRotation()))));
            config.markChanged();
            done.complete(Optional.of(new Changed(before, new Spawn(world.getName(), 1, at.x(), at.y(), at.z()))));
        });
        return done;
    }

    @Override
    public CompletableFuture<Optional<Changed>> reset(String worldName) {
        CompletableFuture<Optional<Changed>> done = new CompletableFuture<>();
        World world = Universe.get().getWorld(worldName);
        if (world == null) {
            done.complete(Optional.empty());
            return done;
        }
        done.completeOnTimeout(Optional.empty(), WORLD_ANSWER_SECONDS, TimeUnit.SECONDS);
        Runnable task = () -> {
            try {
                if (done.isDone()) {
                    return;
                }
                WorldConfig config = world.getWorldConfig();
                Spawn before = describe(world);
                // What /spawn set default does, and markChanged as well, which it forgets.
                config.setSpawnProvider(null);
                config.markChanged();
                done.complete(Optional.of(new Changed(before, describe(world))));
            } catch (Throwable e) {
                log.error("Could not clear the spawn of " + worldName, e);
                Failures.throwIfFatal(e);
                done.complete(Optional.empty());
            }
        };
        if (world.isInThread()) {
            task.run();
        } else if (!WorldTasks.run(world, task, () -> done.completeAsync(Optional::empty), log)) {
            done.complete(Optional.empty());
        }
        return done;
    }
}
