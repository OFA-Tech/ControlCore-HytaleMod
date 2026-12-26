package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.builtin.teleport.TeleportPlugin;
import com.hypixel.hytale.builtin.teleport.components.TeleportHistory;
import com.hypixel.hytale.codec.ExtraInfo;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.WorldConfig;
import com.hypixel.hytale.server.core.universe.world.chunk.heightmap.HeightmapColumn;
import com.hypixel.hytale.server.core.universe.world.spawn.GlobalSpawnProvider;
import com.hypixel.hytale.server.core.universe.world.spawn.ISpawnProvider;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldAnswer;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldTasks;
import org.bson.BsonDocument;
import org.bson.BsonValue;
import org.bson.json.JsonMode;
import org.bson.json.JsonWriterSettings;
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
    public CompletableFuture<Boolean> go(PlayerId player, String worldName, java.util.function.BooleanSupplier claim) {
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
            // As /spawn does (SpawnUtil.teleportWhenResolved), and /back finds the place the player left. The claim
            // is asked last, on the player's world thread: the player may have been stopped since the service looked.
            provider.getSpawnPointAsync(target, uuid.getUuid()).whenComplete((spawn, failure) -> {
                if (failure != null) {
                    log.warn("Could not send " + player + " to the spawn of " + worldName + ": "
                            + Failures.withoutText(failure));
                    done.complete(false);
                    return;
                }
                Runnable move = () -> {
                    try {
                        if (!ref.isValid() || !claim.getAsBoolean()) {
                            done.complete(false);
                            return;
                        }
                        store.ensureAndGetComponent(ref, TeleportHistory.getComponentType())
                                .append(playerWorld, left, leftFacing, "World " + target.getName() + "'s spawn");
                        ref.getStore()
                                .addComponent(
                                        ref, Teleport.getComponentType(), Teleport.createForPlayer(target, spawn));
                        done.complete(true);
                    } catch (RuntimeException e) {
                        log.warn("Could not send " + player + " to the spawn of " + worldName + ": "
                                + Failures.withoutText(e));
                        done.complete(false);
                    }
                };
                if (!WorldTasks.run(playerWorld, move, () -> done.complete(false), log)) {
                    done.complete(false);
                }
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
            String beforeProvider = providerText(config);
            Vector3d at = new Vector3d(transform.getPosition());
            // What /spawn set does, and markChanged as well: it is what makes Hytale write the config.
            config.setSpawnProvider(
                    new GlobalSpawnProvider(new Transform(new Vector3d(at), new Rotation3f(head.getRotation()))));
            config.markChanged();
            done.complete(Optional.of(new Changed(
                    before,
                    new Spawn(world.getName(), 1, at.x(), at.y(), at.z()),
                    beforeProvider,
                    providerText(config))));
        });
        return done;
    }

    /**
     * What the config itself holds as the world's spawn provider, written as Hytale writes it into the world's config
     * file; empty if it holds none. A provider is private to the config, so this is the only way to read or keep it
     * whole, and the same codec reads it back.
     */
    private static String providerText(WorldConfig config) {
        BsonValue document = WorldConfig.CODEC.encode(config, ExtraInfo.THREAD_LOCAL.get());
        BsonValue provider = document != null && document.isDocument()
                ? document.asDocument().get("SpawnProvider")
                : null;
        if (provider == null || provider.isNull()) {
            return "";
        }
        return provider.isDocument()
                ? provider.asDocument()
                        .toJson(JsonWriterSettings.builder()
                                .outputMode(JsonMode.EXTENDED)
                                .build())
                : provider.toString();
    }

    /** Runs on the world's own thread, as the world's answer; empty or the given failure if it does not come. */
    private <T> CompletableFuture<T> onWorld(
            String name, String doing, T failure, java.util.function.Function<World, T> job) {
        World world = Universe.get().getWorld(name);
        if (world == null) {
            return CompletableFuture.completedFuture(failure);
        }
        // The change is on the world's thread: one that started is waited for and told as it happened.
        WorldAnswer<T> answer = WorldAnswer.giveUpAfter(Duration.ofSeconds(WORLD_ANSWER_SECONDS), failure);
        Runnable task = () -> {
            if (!answer.start()) {
                return;
            }
            try {
                answer.finish(job.apply(world));
            } catch (Throwable e) {
                log.error("Could not " + doing + " " + name, e);
                Failures.throwIfFatal(e);
                answer.finish(failure);
            }
        };
        if (world.isInThread()) {
            task.run();
        } else if (!WorldTasks.run(world, task, () -> answer.dropped(failure), log)) {
            answer.giveUp(failure);
        }
        return answer.future();
    }

    @Override
    public CompletableFuture<Optional<Changed>> reset(String worldName) {
        return onWorld(worldName, "clear the spawn of", Optional.empty(), world -> {
            WorldConfig config = world.getWorldConfig();
            Spawn before = describe(world);
            String beforeProvider = providerText(config);
            // What /spawn set default does, and markChanged as well, which it forgets.
            config.setSpawnProvider(null);
            config.markChanged();
            return Optional.of(new Changed(before, describe(world), beforeProvider, providerText(config)));
        });
    }

    @Override
    public CompletableFuture<Restored> restore(String worldName, String expectedNow, String old) {
        return onWorld(worldName, "put back the spawn of", Restored.FAILED, world -> {
            WorldConfig config = world.getWorldConfig();
            if (!providerText(config).equals(expectedNow)) {
                return Restored.CHANGED;
            }
            ISpawnProvider provider = null;
            if (!old.isEmpty()) {
                // Read back first: one that does not read leaves the config as it is.
                provider = ISpawnProvider.CODEC.decode(BsonDocument.parse(old), ExtraInfo.THREAD_LOCAL.get());
                if (provider == null) {
                    log.error(
                            "The old spawn provider of " + worldName + " could not be read back",
                            new IllegalStateException("decoded to nothing"));
                    return Restored.FAILED;
                }
            }
            config.setSpawnProvider(provider);
            config.markChanged();
            return Restored.DONE;
        });
    }
}
