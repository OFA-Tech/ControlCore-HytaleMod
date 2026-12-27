package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import com.hypixel.hytale.protocol.Packet;
import com.hypixel.hytale.protocol.ToServerPacket;
import com.hypixel.hytale.protocol.packets.interaction.SyncInteractionChains;
import com.hypixel.hytale.protocol.packets.interface_.ChatMessage;
import com.hypixel.hytale.protocol.packets.player.ClientMovement;
import com.hypixel.hytale.server.core.io.PacketHandler;
import com.hypixel.hytale.server.core.io.ServerManager;
import com.hypixel.hytale.server.core.io.adapter.PacketAdapters;
import com.hypixel.hytale.server.core.io.adapter.PacketFilter;
import com.hypixel.hytale.server.core.io.adapter.PlayerPacketFilter;
import com.hypixel.hytale.server.core.io.handlers.GenericPacketHandler;
import com.hypixel.hytale.server.core.io.handlers.IPacketHandler;
import com.hypixel.hytale.server.core.io.handlers.SubPacketHandler;
import com.hypixel.hytale.server.core.io.handlers.game.GamePacketHandler;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class InboundPacketHooks {

    /** False when the read fails: what it failed on may quote what was typed, so only its kind is logged. */
    static boolean quietly(BooleanSupplier read, String doing, Supplier<String> who, Log log) {
        try {
            return read.getAsBoolean();
        } catch (RuntimeException e) {
            log.error(doing + who.get(), Failures.withoutText(e));
            return false;
        }
    }

    static boolean watched(Packet packet) {
        return packet instanceof SyncInteractionChains
                || packet instanceof ClientMovement
                || packet instanceof ChatMessage;
    }

    private final Log log;
    private final List<PlayerPacketFilter> filters = new CopyOnWriteArrayList<>();
    private final Set<PacketHandler> hooked =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private boolean subHandlerRegistered;
    private PacketFilter fallback;
    private volatile Field handlersField;
    private volatile boolean nativeLookupFailed;
    private volatile ChatObservation chatObservation;
    private final AtomicBoolean chatWarning = new AtomicBoolean();

    private record ChatObservation(BooleanSupplier watching, BiConsumer<PlayerRef, ChatMessage> accept) {}

    public InboundPacketHooks(Log log) {
        this.log = log;
    }

    synchronized void add(PlayerPacketFilter filter) {
        if (!filters.contains(filter)) {
            filters.add(filter);
        }
        hook();
    }

    /** Asked before the others: a chat message it drops must not reach them (a dropped command is no key press). */
    synchronized void addFirst(PlayerPacketFilter filter) {
        if (!filters.contains(filter)) {
            filters.addFirst(filter);
        }
        hook();
    }

    void observeAcceptedChat(BooleanSupplier watching, BiConsumer<PlayerRef, ChatMessage> observer) {
        chatObservation = new ChatObservation(watching, observer);
    }

    private void hook() {
        if (!subHandlerRegistered) {
            subHandlerRegistered = true;
            ServerManager.get().registerSubPacketHandlers(this::hooksFor);
        }
        if (fallback == null) {
            fallback = this::fallback;
            PacketAdapters.registerInbound(fallback);
        }
    }

    synchronized void remove(PlayerPacketFilter filter) {
        filters.remove(filter);
        if (filters.isEmpty() && fallback != null) {
            PacketAdapters.deregisterInbound(fallback);
            fallback = null;
        }
    }

    private SubPacketHandler hooksFor(IPacketHandler handler) {
        return () -> {
            if (handler instanceof GamePacketHandler game) {
                hooked.add(game);
                hook(game, SyncInteractionChains.PACKET_ID, packet -> game.handle((SyncInteractionChains) packet));
                hook(game, ClientMovement.PACKET_ID, packet -> game.handle((ClientMovement) packet));
                hook(game, ChatMessage.PACKET_ID, packet -> game.handle((ChatMessage) packet));
            }
        };
    }

    private void hook(GamePacketHandler game, int packetId, Consumer<ToServerPacket> builtIn) {
        Optional<Consumer<ToServerPacket>> original = current(game, packetId);
        Consumer<ToServerPacket> next = original.orElse(builtIn);
        // A replacement may consume or rewrite the packet. The fallback filter also runs before other adapters.
        boolean nativeHandler = original.isPresent() && next.getClass().getNestHost() == GamePacketHandler.class;
        game.registerHandler(packetId, packet -> {
            if (!filtered(game.getPlayerRef(), packet)) {
                observeChat(game.getPlayerRef(), packet, nativeHandler);
                next.accept(packet);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private Optional<Consumer<ToServerPacket>> current(GamePacketHandler game, int packetId) {
        if (nativeLookupFailed) {
            return Optional.empty();
        }
        try {
            Field field = handlersField;
            if (field == null) {
                field = GenericPacketHandler.class.getDeclaredField("handlers");
                field.setAccessible(true);
                handlersField = field;
            }
            Consumer<ToServerPacket>[] handlers = (Consumer<ToServerPacket>[]) field.get(game);
            return handlers != null && packetId < handlers.length
                    ? Optional.ofNullable(handlers[packetId])
                    : Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException e) {
            nativeLookupFailed = true;
            log.warn("Could not read Hytale's packet handlers, using its public handlers instead: " + e);
            return Optional.empty();
        }
    }

    private boolean fallback(PacketHandler handler, Packet packet) {
        if (!watched(packet) || !(handler instanceof GamePacketHandler game)) {
            return false;
        }
        if (hooked.contains(handler)) {
            // A later sub-handler can replace our wrapper during registration.
            if (!chatWarning.get()
                    && chatObserver(packet) != null
                    && current(game, ChatMessage.PACKET_ID)
                            .filter(next -> next.getClass().getNestHost() == InboundPacketHooks.class)
                            .isEmpty()) {
                warnUnobservable();
            }
            return false;
        }
        boolean blocked = filtered(game.getPlayerRef(), packet);
        if (!blocked) {
            observeChat(game.getPlayerRef(), packet, false);
        }
        return blocked;
    }

    void observeChat(PlayerRef player, Packet packet, boolean nativeHandler) {
        ChatObservation observer = chatObserver(packet);
        if (observer == null) {
            return;
        }
        if (nativeHandler) {
            observer.accept().accept(player, (ChatMessage) packet);
        } else {
            warnUnobservable();
        }
    }

    private ChatObservation chatObserver(Packet packet) {
        ChatObservation observer = chatObservation;
        if (!(packet instanceof ChatMessage chat)
                || chat.message == null
                || !chat.message.startsWith("/")
                || observer == null
                || !observer.watching().getAsBoolean()) {
            return null;
        }
        return observer;
    }

    private void warnUnobservable() {
        if (chatWarning.compareAndSet(false, true)) {
            log.warn("Command automation cannot observe typed commands without Hytale's native chat handler.");
        }
    }

    private boolean filtered(PlayerRef player, Packet packet) {
        if (player == null) {
            return false;
        }
        boolean blocked = false;
        for (PlayerPacketFilter filter : filters) {
            blocked |= quietly(
                    () -> filter.test(player, packet), "Could not read the input of ", player::getUsername, log);
            if (blocked && packet instanceof ChatMessage) {
                break;
            }
        }
        return blocked;
    }
}
