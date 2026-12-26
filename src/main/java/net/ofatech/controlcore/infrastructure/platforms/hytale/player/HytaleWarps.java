package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.builtin.teleport.TeleportPlugin;
import com.hypixel.hytale.builtin.teleport.commands.event.ModifyWarpEvent;
import com.hypixel.hytale.builtin.teleport.commands.event.RemoveWarpEvent;
import com.hypixel.hytale.builtin.teleport.commands.event.ReplaceWarpEvent;
import com.hypixel.hytale.builtin.teleport.components.TeleportHistory;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.math.vector.Transform;
import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.Universe;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.WarpSwap;
import net.ofatech.controlcore.domain.ports.game.Warps;
import net.ofatech.controlcore.domain.ports.system.Log;
import org.joml.Vector3d;

/**
 * Hytale's warps (builtin Teleport plugin). {@code Warp} is marked deprecated there ("will be rewritten"), so every
 * use of it stays in this class.
 */
@SuppressWarnings("deprecation")
public final class HytaleWarps implements Warps {

    private final HytalePlayerAdmin admin;
    private final Log log;

    public HytaleWarps(HytalePlayerAdmin admin, Log log) {
        this.admin = admin;
        this.log = log;
    }

    private static TeleportPlugin plugin() {
        return TeleportPlugin.get();
    }

    @Override
    public boolean available() {
        TeleportPlugin plugin = plugin();
        return plugin != null && plugin.isWarpsLoaded();
    }

    /** Every field the warps file keeps; a warp without a transform has no place and no facing. */
    private static Warps.Warp shown(com.hypixel.hytale.builtin.teleport.Warp warp) {
        Transform transform = warp.getTransform();
        Vector3d at = transform == null ? new Vector3d(Double.NaN, Double.NaN, Double.NaN) : transform.getPosition();
        Rotation3f turn = transform == null ? null : transform.getRotation();
        return new Warps.Warp(
                warp.getId(),
                warp.getWorld(),
                at.x,
                at.y,
                at.z,
                turn == null ? Float.NaN : turn.pitch(),
                turn == null ? Float.NaN : turn.yaw(),
                turn == null ? Float.NaN : turn.roll(),
                warp.getCreator(),
                warp.getCreationDate() == null ? null : warp.getCreationDate().toString(),
                warp.getVersion());
    }

    /** The warp as it was, built the way Hytale builds one; the world must be loaded. */
    private static com.hypixel.hytale.builtin.teleport.Warp rebuilt(Warps.Warp warp) {
        var world = Universe.get().getWorld(warp.world());
        var made = new com.hypixel.hytale.builtin.teleport.Warp(
                new Transform(warp.x(), warp.y(), warp.z(), warp.pitch(), warp.yaw(), warp.roll()),
                warp.id(),
                world,
                warp.creator(),
                warp.created() == null ? null : Instant.parse(warp.created()));
        made.setVersion(warp.version());
        return made;
    }

    @Override
    public boolean hasWorld(String world) {
        return world != null && Universe.get().getWorld(world) != null;
    }

    /**
     * Compares first and swaps only what was compared: {@code removeWarp(held)} takes the warp only while it is still
     * that one, and {@code addWarp(.., false)} puts one only where none is. Whatever another thread did in between
     * stays, and the answer says so.
     */
    @Override
    public Restored restore(Optional<Warps.Warp> expectedNow, Optional<Warps.Warp> old) {
        return WarpSwap.swap(TABLE, expectedNow, old, log);
    }

    private static final WarpSwap.Table<com.hypixel.hytale.builtin.teleport.Warp> TABLE = new WarpSwap.Table<>() {
        @Override
        public Optional<com.hypixel.hytale.builtin.teleport.Warp> held(String id) {
            return find(id);
        }

        @Override
        public Warps.Warp shown(com.hypixel.hytale.builtin.teleport.Warp held) {
            return HytaleWarps.shown(held);
        }

        @Override
        public com.hypixel.hytale.builtin.teleport.Warp build(Warps.Warp warp) {
            return rebuilt(warp);
        }

        @Override
        public boolean removeIfSame(com.hypixel.hytale.builtin.teleport.Warp held) {
            return plugin().removeWarp(held);
        }

        @Override
        public boolean addIfAbsent(com.hypixel.hytale.builtin.teleport.Warp made) {
            return plugin().addWarp(made, false);
        }
    };

    @Override
    public List<Warps.Warp> all() {
        TeleportPlugin plugin = plugin();
        if (plugin == null) {
            return List.of();
        }
        List<Warps.Warp> found = new ArrayList<>();
        for (com.hypixel.hytale.builtin.teleport.Warp warp : plugin.getWarps().values()) {
            found.add(shown(warp));
        }
        return found;
    }

    private static Optional<com.hypixel.hytale.builtin.teleport.Warp> find(String id) {
        return Optional.ofNullable(plugin().getWarps().get(id.toLowerCase(Locale.ROOT)));
    }

    @Override
    public Optional<Veto> veto(Warps.Warp warp, boolean remove) {
        Optional<com.hypixel.hytale.builtin.teleport.Warp> held = find(warp.id());
        if (held.isEmpty()) {
            return Optional.empty();
        }
        try {
            ModifyWarpEvent result;
            if (remove) {
                var dispatch = HytaleServer.get().getEventBus().dispatchFor(RemoveWarpEvent.class);
                result = dispatch.hasListener() ? dispatch.dispatch(new RemoveWarpEvent(held.get())) : null;
            } else {
                var dispatch = HytaleServer.get().getEventBus().dispatchFor(ReplaceWarpEvent.class);
                result = dispatch.hasListener() ? dispatch.dispatch(new ReplaceWarpEvent(held.get())) : null;
            }
            if (result == null || !result.isCancelled()) {
                return Optional.empty();
            }
            return Optional.of(new Veto(Optional.ofNullable(result.getCancelReason())
                    .map(reason -> reason.getRawText() != null ? reason.getRawText() : reason.getMessageId())));
        } catch (RuntimeException e) {
            Failures.throwIfFatal(e);
            // Hytale's bus catches a throwing listener itself; this is a failure to ask or to read the answer.
            log.error("A mod failed while it was asked whether the warp " + warp.id() + " may change", e);
            return Optional.of(new Veto(Optional.empty()));
        }
    }

    @Override
    public CompletableFuture<Optional<Placed>> placeAt(PlayerId player, String id, String creator) {
        CompletableFuture<Optional<Placed>> done = new CompletableFuture<>();
        admin.onWorldThread(player, "read where to set a warp for", done, Optional.empty(), (ref, store) -> {
            TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
            HeadRotation head = store.getComponent(ref, HeadRotation.getComponentType());
            if (transform == null || head == null) {
                done.complete(Optional.empty());
                return;
            }
            var world = store.getExternalData().getWorld();
            com.hypixel.hytale.builtin.teleport.Warp warp = new com.hypixel.hytale.builtin.teleport.Warp(
                    new Transform(new Vector3d(transform.getPosition()), new Rotation3f(head.getRotation())),
                    id,
                    world,
                    creator,
                    Instant.now());
            done.complete(Optional.of(new Placed() {
                @Override
                public Warps.Warp warp() {
                    return shown(warp);
                }

                @Override
                public Kept keep(boolean replace) {
                    Optional<Warps.Warp> old = find(id).map(HytaleWarps::shown);
                    boolean done = plugin().addWarp(warp, replace);
                    return new Kept(done, done ? old : Optional.empty());
                }
            }));
        });
        return done;
    }

    @Override
    public Optional<Warps.Warp> remove(String id) {
        Optional<com.hypixel.hytale.builtin.teleport.Warp> held = find(id);
        if (held.isEmpty()) {
            return Optional.empty();
        }
        // Only if it is still the warp that was looked at: one set under the same name meanwhile stays.
        return plugin().removeWarp(held.get()) ? held.map(HytaleWarps::shown) : Optional.empty();
    }

    @Override
    public CompletableFuture<Boolean> go(PlayerId player, String id, java.util.function.BooleanSupplier claim) {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        Optional<com.hypixel.hytale.builtin.teleport.Warp> warp = find(id);
        if (warp.isEmpty() || Universe.get().getWorld(warp.get().getWorld()) == null) {
            done.complete(false);
            return done;
        }
        admin.onWorldThread(player, "send to a warp", done, false, (ref, store) -> {
            Teleport teleport = warp.get().toTeleport();
            TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
            HeadRotation head = store.getComponent(ref, HeadRotation.getComponentType());
            // Asked last, on this thread: the player may have been stopped since the service looked.
            if (teleport == null || transform == null || head == null || !claim.getAsBoolean()) {
                done.complete(false);
                return;
            }
            // As /warp go does, so /back finds the place the player left.
            store.ensureAndGetComponent(ref, TeleportHistory.getComponentType())
                    .append(
                            store.getExternalData().getWorld(),
                            new Vector3d(transform.getPosition()),
                            new Rotation3f(head.getRotation()),
                            "Warp '" + warp.get().getId() + '\'');
            store.addComponent(ref, Teleport.getComponentType(), teleport);
            done.complete(true);
        });
        return done;
    }
}
