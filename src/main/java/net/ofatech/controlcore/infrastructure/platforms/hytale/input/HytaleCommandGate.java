package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import com.hypixel.hytale.protocol.Packet;
import com.hypixel.hytale.protocol.packets.interface_.ChatMessage;
import com.hypixel.hytale.server.core.io.adapter.PlayerPacketFilter;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandGate;

/**
 * Sees what a player types before {@code GamePacketHandler.handle} sends a line that starts with a slash to the
 * command manager. A command started by another mod, a macro, {@code /sudo} or the console does not pass here.
 */
public final class HytaleCommandGate implements CommandGate, PlayerPacketFilter {

    private final InboundPacketHooks hooks;
    private volatile Rules rules;

    public HytaleCommandGate(InboundPacketHooks hooks) {
        this.hooks = hooks;
    }

    @Override
    public void listen(Rules rules) {
        this.rules = rules;
        hooks.addFirst(this);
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
