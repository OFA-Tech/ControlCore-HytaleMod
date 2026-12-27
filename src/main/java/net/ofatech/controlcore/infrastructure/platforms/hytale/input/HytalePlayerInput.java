package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import com.hypixel.hytale.protocol.ForkedChainId;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.protocol.Packet;
import com.hypixel.hytale.protocol.packets.interaction.CancelInteractionChain;
import com.hypixel.hytale.protocol.packets.interaction.SyncInteractionChain;
import com.hypixel.hytale.protocol.packets.interaction.SyncInteractionChains;
import com.hypixel.hytale.protocol.packets.interface_.ChatMessage;
import com.hypixel.hytale.protocol.packets.player.ClientMovement;
import com.hypixel.hytale.server.core.io.adapter.PlayerPacketFilter;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.RootInteraction;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.keys.KeySignal;
import net.ofatech.controlcore.domain.ports.game.PlayerInput;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class HytalePlayerInput implements PlayerInput, PlayerPacketFilter {

    private static final long TAP_MILLIS = 500;
    private static final int MAX_CANCELLED = 256;
    private static final Set<KeySignal> CHARGING_SIGNALS =
            Set.of(KeySignal.ABILITY_1, KeySignal.ABILITY_2, KeySignal.ABILITY_3, KeySignal.ABILITY_4);
    private final ChainCharge chainCharge;
    // Cap on simultaneously tracked open chains per player so the map cannot grow without limit.
    private static final int MAX_OPEN_CHAINS = 256;
    private static final Set<String> GAME_MODE_COMMANDS =
            Set.of("gm a", "gm c", "gm adventure", "gm creative", "gamemode a", "gamemode c");

    private final Log log;
    private final InboundPacketHooks hooks;
    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private volatile Listener listener;

    /** Told when a hold on one of the charging keys ends, for the input probe. */
    public interface HoldEnds {
        void ended(PlayerRef player, KeySignal signal, boolean cancelled, long heldMillis);
    }

    private final HoldEnds holdEnds;

    @SuppressWarnings("deprecation")
    public HytalePlayerInput(Log log, InboundPacketHooks hooks, HoldEnds holdEnds) {
        this(log, hooks, () -> RootInteraction.getRootInteractionIdOrUnknown("ControlCore_ChargeKey"), holdEnds);
    }

    @SuppressWarnings("deprecation")
    HytalePlayerInput(Log log, InboundPacketHooks hooks, IntSupplier ourRootId, HoldEnds holdEnds) {
        this.holdEnds = holdEnds;
        this.log = log;
        this.hooks = hooks;
        this.chainCharge = new ChainCharge(ourRootId);
    }

    @Override
    public synchronized void listen(Listener listener) {
        this.listener = listener;
        hooks.add(this);
    }

    @Override
    public void forget(PlayerId player) {
        states.remove(player.value());
    }

    @Override
    public synchronized void stop() {
        listener = null;
        hooks.remove(this);
        states.clear();
    }

    @Override
    public boolean test(PlayerRef player, Packet packet) {
        Listener current = listener;
        if (current == null || player == null || player.getUuid() == null) {
            return false;
        }
        return InboundPacketHooks.quietly(
                () -> read(player, current, packet), "Could not read key input of ", player::getUsername, log);
    }

    private boolean read(PlayerRef player, Listener current, Packet packet) {
        return switch (packet) {
            case SyncInteractionChains chains -> chains(player, current, chains);
            case ClientMovement movement -> {
                movement(player, current, movement.movementStates);
                yield false;
            }
            case ChatMessage chat ->
                gameModeCommand(chat.message)
                        && current.pressed(PlayerId.of(player.getUuid()), KeySignal.GAME_MODE_SWAP);
            default -> false;
        };
    }

    private boolean chains(PlayerRef player, Listener current, SyncInteractionChains chains) {
        SyncInteractionChain[] updates = chains.updates;
        if (updates == null || updates.length == 0) {
            return false;
        }
        PlayerId id = PlayerId.of(player.getUuid());
        State state = state(player.getUuid());
        List<SyncInteractionChain> kept = new ArrayList<>(updates.length);
        List<CancelInteractionChain> cancels = new ArrayList<>();
        for (SyncInteractionChain chain : updates) {
            if (chain == null) {
                continue;
            }
            if (!chain.initial) {
                endHold(state, player, chain, current);
            }
            if (state.cancelled.contains(chain.chainId)) {
                continue;
            }
            KeySignal signal = chain.initial ? signal(chain) : null;
            if (signal != null) {
                state.pressedDuringWalk = true;
                boolean blocked = current.pressed(id, signal);
                if (CHARGING_SIGNALS.contains(signal)) {
                    boolean ours = chainCharge.isOurChain(chain);
                    // Track the hold for release regardless of whether the press blocked the game action, so
                    // keepGameAction actions also get their release callback. Only our own charging root keeps
                    // the chain alive; every other chain is cancelled exactly as before.
                    if (ours) {
                        if (state.openChains.size() >= MAX_OPEN_CHAINS) {
                            state.openChains.clear();
                        }
                        state.openChains.put(chain.chainId, new Hold(signal, System.nanoTime()));
                        // A very fast tap can be over in the packet that starts it.
                        endHold(state, player, chain, current);
                    }
                    if (blocked && !ours) {
                        ForkedChainId forked = chain.forkedId == null ? null : new ForkedChainId(chain.forkedId);
                        cancels.add(new CancelInteractionChain(chain.chainId, forked));
                        if (state.cancelled.size() >= MAX_CANCELLED) {
                            state.cancelled.clear();
                        }
                        state.cancelled.add(chain.chainId);
                        continue;
                    }
                    kept.add(chain);
                    continue;
                }
                if (blocked) {
                    ForkedChainId forked = chain.forkedId == null ? null : new ForkedChainId(chain.forkedId);
                    cancels.add(new CancelInteractionChain(chain.chainId, forked));
                    if (state.cancelled.size() >= MAX_CANCELLED) {
                        state.cancelled.clear();
                    }
                    state.cancelled.add(chain.chainId);
                    continue;
                }
            }
            kept.add(chain);
        }
        if (kept.size() == updates.length) {
            return false;
        }
        cancels.forEach(cancel -> player.getPacketHandler().writeNoCache(cancel));
        chains.updates = kept.toArray(SyncInteractionChain[]::new);
        return kept.isEmpty();
    }

    private void movement(PlayerRef player, Listener current, MovementStates movement) {
        if (movement == null) {
            return;
        }
        PlayerId id = PlayerId.of(player.getUuid());
        State state = state(player.getUuid());
        Set<KeySignal> held = EnumSet.noneOf(KeySignal.class);
        if (movement.crouching) {
            held.add(KeySignal.CROUCHING);
        }
        if (movement.walking) {
            held.add(KeySignal.WALKING);
        }
        if (movement.sprinting) {
            held.add(KeySignal.SPRINTING);
        }
        if (movement.jumping) {
            held.add(KeySignal.JUMPING);
        }
        if (!movement.horizontalIdle) {
            held.add(KeySignal.MOVING);
        } else if (movement.idle) {
            held.add(KeySignal.STANDING_STILL);
        }
        boolean tapped = walkTap(state, movement);
        if (!held.equals(state.held)) {
            state.held = held;
            current.held(id, Set.copyOf(held));
        }
        if (tapped) {
            current.pressed(id, KeySignal.WALK_TAP);
        }
    }

    private static boolean walkTap(State state, MovementStates movement) {
        long now = System.currentTimeMillis();
        if (movement.walking) {
            if (state.walkStart < 0) {
                state.walkStart = now;
                state.pressedDuringWalk = false;
                state.movedDuringWalk = false;
            }
            state.movedDuringWalk |= !movement.horizontalIdle;
            return false;
        }
        if (state.walkStart < 0) {
            return false;
        }
        boolean tap = now - state.walkStart <= TAP_MILLIS && !state.movedDuringWalk && !state.pressedDuringWalk;
        state.walkStart = -1;
        return tap;
    }

    private static KeySignal signal(SyncInteractionChain chain) {
        if (chain.interactionType == null) {
            return null;
        }
        return switch (chain.interactionType) {
            case Primary -> KeySignal.PRIMARY;
            case Secondary -> KeySignal.SECONDARY;
            case Ability1 -> KeySignal.ABILITY_1;
            case Ability2 -> KeySignal.ABILITY_2;
            case Ability3 -> KeySignal.ABILITY_3;
            case Ability4 -> KeySignal.ABILITY_4;
            case Dodge -> KeySignal.DODGE;
            case Use -> KeySignal.USE;
            case Pick -> KeySignal.PICK;
            case GameModeSwap -> KeySignal.GAME_MODE_SWAP;
            case SwapFrom ->
                chain.data != null && chain.data.targetSlot >= 0 && chain.data.targetSlot < 9
                        ? KeySignal.hotbar(chain.data.targetSlot + 1)
                        : null;
            default -> null;
        };
    }

    private static boolean gameModeCommand(String message) {
        if (message == null) {
            return false;
        }
        String command = message.strip().toLowerCase(Locale.ROOT);
        command = command.startsWith("/") ? command.substring(1).strip() : command;
        return GAME_MODE_COMMANDS.contains(command);
    }

    private State state(UUID player) {
        return states.computeIfAbsent(player, ignored -> new State());
    }

    private void endHold(State state, PlayerRef player, SyncInteractionChain chain, Listener current) {
        Hold hold = state.openChains.get(chain.chainId);
        Boolean cancelled = hold == null ? null : chainCharge.endOfHold(chain);
        if (cancelled != null) {
            state.openChains.remove(chain.chainId);
            holdEnds.ended(player, hold.signal(), cancelled, (System.nanoTime() - hold.since()) / 1_000_000);
            current.released(PlayerId.of(player.getUuid()), hold.signal(), cancelled);
        }
    }

    private record Hold(KeySignal signal, long since) {}

    private static final class State {
        private final Set<Integer> cancelled = ConcurrentHashMap.newKeySet();
        // Interaction chains whose press we started and whose end (release or cancel) we are waiting for:
        // chain id -> signal and start. Only charging signals are tracked here.
        private final Map<Integer, Hold> openChains = new ConcurrentHashMap<>();
        private Set<KeySignal> held = Set.of();
        private long walkStart = -1;
        private boolean movedDuringWalk;
        private boolean pressedDuringWalk;
    }
}
