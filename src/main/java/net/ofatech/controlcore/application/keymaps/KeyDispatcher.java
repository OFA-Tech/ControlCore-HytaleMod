package net.ofatech.controlcore.application.keymaps;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.ofatech.controlcore.application.players.CommandChecks;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.keys.KeyCombo;
import net.ofatech.controlcore.domain.model.keys.KeySignal;
import net.ofatech.controlcore.domain.model.keys.KeyTrigger;
import net.ofatech.controlcore.domain.ports.game.CommandRunner;
import net.ofatech.controlcore.domain.ports.game.PlayerInput;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class KeyDispatcher implements PlayerInput.Listener {

    private final KeymapRegistry keymaps;
    private final CommandRunner runner;
    private final Players players;
    private final CommandChecks checks;
    private final Clock clock;
    private final Log log;
    private final Map<PlayerId, Set<KeySignal>> held = new ConcurrentHashMap<>();
    private final Map<String, Instant> lastFired = new ConcurrentHashMap<>();
    // The actions whose press started a hold for a player and signal: player -> signal -> set of actions.
    // Each action keeps the future of its press, so its release runs after it. Keyed by action so a repeated press of
    // the same action doesn't double-track, and every action that fired
    // on a press gets its release. Cleared when the key is let go or the player leaves.
    private final Map<PlayerId, Map<KeySignal, Map<KeyAction, CompletableFuture<Void>>>> openHolds =
            new ConcurrentHashMap<>();
    private volatile boolean keepGameActions;

    public KeyDispatcher(
            KeymapRegistry keymaps, CommandRunner runner, Players players, CommandChecks checks, Clock clock, Log log) {
        this.keymaps = keymaps;
        this.runner = runner;
        this.players = players;
        this.checks = checks;
        this.clock = clock;
        this.log = log;
    }

    @Override
    public boolean pressed(PlayerId player, KeySignal signal) {
        Set<KeySignal> current = held.getOrDefault(player, Set.of());
        List<KeyAction> best = new ArrayList<>();
        int bestHeld = -1;
        for (KeyAction action : keymaps.actionsFor(player)) {
            int matched = matchedHeld(action, player, signal, current);
            if (matched > bestHeld) {
                best.clear();
                bestHeld = matched;
            }
            if (matched >= 0 && matched == bestHeld) {
                best.add(action);
            }
        }
        // A press that never got an end (instant key, or an item answered it) must not be released by a later one.
        Map<KeySignal, Map<KeyAction, CompletableFuture<Void>>> open = openHolds.get(player);
        Map<KeyAction, CompletableFuture<Void>> stale = open == null ? null : open.get(signal);
        if (stale != null) {
            stale.keySet().retainAll(best);
        }
        boolean block = false;
        for (KeyAction action : best) {
            CompletableFuture<Void> press = fire(action, player);
            block |= cancelsGameAction(action);
            // No press ran (still cooling down), so there is nothing to release.
            if (press != null) {
                openHold(player, signal, action, press);
            }
        }
        return block && !signal.isHotbar();
    }

    /** Records that {@code action}'s press started the hold of {@code signal} for {@code player}. */
    private void openHold(PlayerId player, KeySignal signal, KeyAction action, CompletableFuture<Void> press) {
        openHolds
                .computeIfAbsent(player, ignored -> new ConcurrentHashMap<>())
                .computeIfAbsent(signal, ignored -> new ConcurrentHashMap<>())
                .put(action, press);
    }

    @Override
    public void released(PlayerId player, KeySignal signal, boolean cancelled) {
        Map<KeySignal, Map<KeyAction, CompletableFuture<Void>>> signals = openHolds.get(player);
        if (signals == null) {
            return;
        }
        Map<KeyAction, CompletableFuture<Void>> actions = signals.remove(signal);
        if (signals.isEmpty()) {
            openHolds.remove(player);
        }
        if (actions == null || actions.isEmpty()) {
            return;
        }
        // The release callback runs on the same thread and with the same permission checks as the press: only
        // fire it if the action is still usable for this player. An action removed mid-hold (or whose owning mod
        // was stopped) is not registered any more, so find() is empty and canUse refuses it; its release is not
        // called. A callback that throws does not break other input: each callback is guarded individually.
        for (Map.Entry<KeyAction, CompletableFuture<Void>> hold : actions.entrySet()) {
            KeyAction action = hold.getKey();
            if (action.onRelease().isEmpty()) {
                continue;
            }
            if (!keymaps.canUse(action, player) || keymaps.find(action.id()).isEmpty()) {
                continue;
            }
            hold.getValue().thenRun(() -> {
                try {
                    runner.runInBackground(
                            "key action release " + action.id(),
                            () -> action.onRelease().get().accept(player, cancelled));
                } catch (RuntimeException e) {
                    log.warn("Release callback for " + action.id() + " threw: " + e);
                }
            });
        }
    }

    private boolean cancelsGameAction(KeyAction action) {
        return switch (keymaps.gameAction(action.id())) {
            case KEEP -> false;
            case REPLACE -> true;
            case SERVER_SETTING -> action.blocksGameAction() && !keepGameActions;
        };
    }

    public void keepGameActions(boolean keep) {
        keepGameActions = keep;
    }

    @Override
    public void held(PlayerId player, Set<KeySignal> now) {
        Set<KeySignal> before = held.getOrDefault(player, Set.of());
        held.put(player, Set.copyOf(now));
        if (before.equals(now)) {
            return;
        }
        for (KeyAction action : keymaps.actionsFor(player)) {
            for (KeyCombo combo : keymaps.keysFor(action.id(), player).combos()) {
                KeyTrigger trigger = combo.trigger().orElse(null);
                if (trigger != null && trigger.firesOnChange(before, now)) {
                    fire(action, player);
                    break;
                }
            }
        }
    }

    public void forget(PlayerId player) {
        held.remove(player);
        lastFired.keySet().removeIf(key -> key.startsWith(player + "|"));
        openHolds.remove(player);
    }

    private int matchedHeld(KeyAction action, PlayerId player, KeySignal signal, Set<KeySignal> current) {
        int best = -1;
        for (KeyCombo combo : keymaps.keysFor(action.id(), player).combos()) {
            KeyTrigger trigger = combo.trigger().orElse(null);
            if (trigger != null && trigger.firesOn(signal, current)) {
                best = Math.max(best, trigger.held().size());
            }
        }
        return best;
    }

    private CompletableFuture<Void> fire(KeyAction action, PlayerId player) {
        Instant now = clock.now();
        String key = player + "|" + action.id();
        Instant last = lastFired.get(key);
        if (last != null && Duration.between(last, now).compareTo(action.repeatCooldown()) < 0) {
            return null;
        }
        lastFired.put(key, now);
        String name = players.find(player).map(info -> info.name()).orElse(player.toString());
        log.debug("Key action " + action.id() + " for " + name);
        action.commandFor(player, name).ifPresent(command -> {
            if (action.runsAsServer()) {
                log.info(name + " ran a command as the server with key action " + action.id());
                runner.runAsServer(command);
            } else if (checks.mayRunFromControl(player, command)) {
                runner.runAs(player, command);
            }
        });
        if (action.onPress().isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        Consumer<PlayerId> code = action.onPress().get();
        CompletableFuture<Void> done = new CompletableFuture<>();
        runner.runInBackground("key action " + action.id(), () -> {
            try {
                code.accept(player);
            } finally {
                done.complete(null);
            }
        });
        return done;
    }
}
