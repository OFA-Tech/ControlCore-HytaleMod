package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import com.hypixel.hytale.protocol.Packet;
import com.hypixel.hytale.protocol.packets.interface_.ChatMessage;
import com.hypixel.hytale.server.core.io.adapter.PlayerPacketFilter;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.util.MessageUtil;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandGate;

/**
 * Sees what a player types before {@code GamePacketHandler.handle} sends a line that starts with a slash to the
 * command manager. A command started by another mod, a macro, {@code /sudo} or the console does not pass here.
 */
public final class HytaleCommandGate implements CommandGate, PlayerPacketFilter {

    private final InboundPacketHooks hooks;
    private volatile Rules rules;
    private volatile Observer observer;

    public HytaleCommandGate(InboundPacketHooks hooks) {
        this.hooks = hooks;
    }

    @Override
    public void listen(Rules rules) {
        this.rules = rules;
        hooks.addFirst(this);
    }

    @Override
    public void observe(Observer observer) {
        this.observer = observer;
        hooks.observeAcceptedChat(observer::watching, this::accepted);
    }

    private void accepted(PlayerRef player, ChatMessage chat) {
        Observer current = observer;
        if (current == null
                || !current.watching()
                || player == null
                || chat.message == null
                || !chat.message.startsWith("/")
                || MessageUtil.containsControlCharacters(chat.message)) {
            return;
        }
        var ref = player.getReference();
        if (ref != null && ref.isValid()) {
            observe(current, player, chat.message.substring(1));
        }
    }

    @Override
    public void controlled(PlayerId player, String command) {
        Observer current = observer;
        if (current != null && current.watching()) {
            PlayerRef sender = Universe.get().getPlayer(player.value());
            if (sender != null) {
                observe(current, sender, command);
            }
        }
    }

    private static void observe(Observer observer, PlayerRef sender, String command) {
        try {
            HytaleCommandPaths.authorized(sender, command)
                    .ifPresent(path -> observer.ran(PlayerId.of(sender.getUuid()), sender.getUsername(), path));
        } catch (Throwable failure) {
            // Unknown permission means no trigger. The exception may contain arguments; never log it.
            Failures.throwIfFatal(failure);
        }
    }

    @Override
    public boolean test(PlayerRef player, Packet packet) {
        Rules current = rules;
        if (current == null
                || player == null
                || player.getUuid() == null
                || !(packet instanceof ChatMessage chat)
                || chat.message == null
                || !chat.message.startsWith("/")) {
            return false;
        }
        return !current.mayRun(PlayerId.of(player.getUuid()), chat.message.substring(1));
    }
}
