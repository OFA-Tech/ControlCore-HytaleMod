package net.ofatech.controlcore.infrastructure.platforms.hytale.event;

import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.event.EventRegistry;
import com.hypixel.hytale.server.core.event.events.BootEvent;
import com.hypixel.hytale.server.core.event.events.player.AddPlayerToWorldEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerDisconnectEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerReadyEvent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.ofatech.controlcore.domain.event.PlayerEnteredWorld;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.infrastructure.platforms.hytale.mapping.Ids;

public final class HytaleGameEvents {

    private final EventRegistry registry;
    private final ComponentRegistryProxy<EntityStore> entities;
    private final EventPublisher publisher;

    public HytaleGameEvents(
            EventRegistry registry, ComponentRegistryProxy<EntityStore> entities, EventPublisher publisher) {
        this.registry = registry;
        this.entities = entities;
        this.publisher = publisher;
    }

    public void register() {
        registry.register(BootEvent.class, (BootEvent event) -> publisher.publish(new ServerStarted()));
        registry.registerGlobal(PlayerReadyEvent.class, (PlayerReadyEvent event) -> onReady(event));
        registry.register(PlayerDisconnectEvent.class, (PlayerDisconnectEvent event) -> onDisconnect(event));
        entities.registerSystem(new GameModeChangeSystem(publisher));
        registry.registerGlobal(AddPlayerToWorldEvent.class, (AddPlayerToWorldEvent event) -> onEnterWorld(event));
    }

    private final Connections connections = new Connections();

    private void onReady(PlayerReadyEvent event) {
        Ref<EntityStore> entity = event.getPlayerRef();
        if (entity == null || !entity.isValid()) {
            return;
        }
        Store<EntityStore> store = entity.getStore();
        PlayerRef ref = store.getComponent(entity, PlayerRef.getComponentType());
        if (ref != null) {
            connections.joined(publisher, Ids.player(ref), ref);
        }
    }

    private void onEnterWorld(AddPlayerToWorldEvent event) {
        if (event.getHolder() == null || event.getWorld() == null) {
            return;
        }
        PlayerRef ref = event.getHolder().getComponent(PlayerRef.getComponentType());
        if (ref != null) {
            connections.entered(publisher, Ids.player(ref), event.getWorld().getName(), ref);
        }
    }

    private void onDisconnect(PlayerDisconnectEvent event) {
        PlayerRef ref = event.getPlayerRef();
        if (ref != null) {
            connections.left(publisher, Ids.player(ref), ref, Universe.get().getPlayer(ref.getUuid()));
        }
    }

    static final class Connections {

        private final Map<Object, AtomicBoolean> gone = Collections.synchronizedMap(new WeakHashMap<>());

        /**
         * Hytale can remove the same connection twice. Once the player is back, a late event of the old one must not
         * wipe the new session.
         */
        void left(EventPublisher publisher, PlayerInfo player, Object connection, Object present) {
            AtomicBoolean left = state(connection);
            synchronized (left) {
                left.set(true);
                if (present == null || present == connection) {
                    publisher.publish(new PlayerLeft(player));
                }
            }
        }

        private AtomicBoolean state(Object connection) {
            return gone.computeIfAbsent(connection, unused -> new AtomicBoolean());
        }

        /** Like a late join: it would leave the world of a player who is gone. */
        void entered(EventPublisher publisher, PlayerInfo player, String world, Object connection) {
            AtomicBoolean left = state(connection);
            synchronized (left) {
                if (!left.get()) {
                    publisher.publish(new PlayerEnteredWorld(player, world));
                }
            }
        }

        /** The world thread can get to "ready" after the connection is gone; that join would never end. */
        void joined(EventPublisher publisher, PlayerInfo player, Object connection) {
            AtomicBoolean left = state(connection);
            synchronized (left) {
                if (!left.get()) {
                    publisher.publish(new PlayerJoined(player));
                }
            }
        }
    }
}
