package net.ofatech.controlcore.infrastructure.platforms.hytale.event;

import com.hypixel.hytale.event.EventPriority;
import com.hypixel.hytale.event.EventRegistry;
import com.hypixel.hytale.server.core.event.events.player.PlayerChatEvent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.ChatGate;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class HytaleChatGate implements ChatGate {

    private final EventRegistry registry;
    private final Log log;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<Observer> observers = new CopyOnWriteArrayList<>();
    private final AtomicBoolean listening = new AtomicBoolean();
    private final AtomicBoolean observing = new AtomicBoolean();
    private volatile BiPredicate<PlayerId, PlayerId> hearing = (listener, sender) -> true;

    public HytaleChatGate(EventRegistry registry, Log log) {
        this.registry = registry;
        this.log = log;
    }

    @Override
    public void listen(Listener listener) {
        listeners.add(listener);
        if (listening.compareAndSet(false, true)) {
            registry.<String, PlayerChatEvent>registerAsyncGlobal(
                    EventPriority.EARLY, PlayerChatEvent.class, future -> future.thenApply(this::filter));
        }
    }

    @Override
    public void observe(Observer observer) {
        observers.add(observer);
        if (observing.compareAndSet(false, true)) {
            registry.<String, PlayerChatEvent>registerAsyncGlobal(
                    EventPriority.LAST, PlayerChatEvent.class, future -> future.thenApply(this::sent));
        }
    }

    @Override
    public void hearing(BiPredicate<PlayerId, PlayerId> listenerHearsSender) {
        hearing = listenerHearsSender;
        observe((sender, name, text) -> {});
    }

    private PlayerChatEvent filter(PlayerChatEvent event) {
        if (event == null || event.isCancelled() || event.getSender() == null) {
            return event;
        }
        PlayerRef sender = event.getSender();
        PlayerId id = PlayerId.of(sender.getUuid());
        if (!allowed(listeners, id, sender.getUsername(), event.getContent(), log)) {
            event.setCancelled(true);
        }
        return event;
    }

    private PlayerChatEvent sent(PlayerChatEvent event) {
        if (event == null || event.isCancelled() || event.getSender() == null) {
            return event;
        }
        PlayerRef sender = event.getSender();
        PlayerId id = PlayerId.of(sender.getUuid());
        // Whether it went to everyone is decided before the listeners who ignore the sender are taken out.
        if (toEveryone(event)) {
            tell(observers, id, sender.getUsername(), event.getContent(), log);
        }
        hideFromThoseWhoIgnore(event, id);
        return event;
    }

    private void hideFromThoseWhoIgnore(PlayerChatEvent event, PlayerId sender) {
        List<PlayerRef> targets = event.getTargets();
        if (targets == null) {
            return;
        }
        try {
            event.setTargets(keeping(targets, target -> hearing.test(PlayerId.of(target.getUuid()), sender), log));
        } catch (RuntimeException e) {
            log.error("Could not hide a chat message from players who ignore its sender", Failures.withoutText(e));
        }
    }

    /** False once a check says no; a check that fails says nothing. */
    static boolean allowed(Iterable<Listener> listeners, PlayerId sender, String name, String text, Log log) {
        for (Listener listener : listeners) {
            try {
                if (!listener.allow(sender, name, text)) {
                    return false;
                }
            } catch (RuntimeException e) {
                log.error("A chat check failed", Failures.withoutText(e));
            }
        }
        return true;
    }

    static void tell(Iterable<Observer> observers, PlayerId sender, String name, String text, Log log) {
        for (Observer observer : observers) {
            try {
                observer.sent(sender, name, text);
            } catch (RuntimeException e) {
                log.error("Could not keep a chat message", Failures.withoutText(e));
            }
        }
    }

    /** A listener whose check fails still gets the message, and the others are still checked. */
    static <T> List<T> keeping(List<T> listeners, Predicate<T> hears, Log log) {
        return listeners.stream()
                .filter(listener -> {
                    try {
                        return hears.test(listener);
                    } catch (RuntimeException e) {
                        log.error(
                                "Could not hide a chat message from a player who may ignore its sender",
                                Failures.withoutText(e));
                        return true;
                    }
                })
                .toList();
    }

    private static boolean toEveryone(PlayerChatEvent event) {
        List<PlayerRef> targets = event.getTargets();
        if (targets == null) {
            return true;
        }
        Set<UUID> reached = new HashSet<>();
        targets.forEach(target -> reached.add(target.getUuid()));
        return Universe.get().getPlayers().stream().allMatch(online -> reached.contains(online.getUuid()));
    }
}
